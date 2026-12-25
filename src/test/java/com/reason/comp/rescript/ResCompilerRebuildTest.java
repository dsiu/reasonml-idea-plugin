package com.reason.comp.rescript;

import com.intellij.openapi.application.*;
import com.intellij.openapi.command.*;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.intellij.testFramework.*;
import com.reason.comp.*;
import com.reason.ide.*;
import com.reason.ide.settings.*;
import org.jetbrains.annotations.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

@RunWith(JUnit4.class)
public class ResCompilerRebuildTest extends ORBasePlatformTestCase {

    private static final String RESCRIPT_JSON = """
            {
              "name": "rebuild-test",
              "sources": [{ "dir": "src", "subdirs": true }],
              "package-specs": [{ "module": "esmodule", "in-source": true }],
              "suffix": ".res.mjs"
            }
            """;

    private Path createStubProject(@NotNull String prefix, @NotNull String scriptBody) throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        Path tempDir = Files.createTempDirectory(prefix).toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());

        Files.createDirectories(tempDir.resolve("src"));
        Files.writeString(tempDir.resolve("rescript.json"), RESCRIPT_JSON, StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("src/App.res"), "let x = 1\n", StandardCharsets.UTF_8);

        Path binDir = tempDir.resolve("node_modules").resolve(platformPkg).resolve("bin");
        Files.createDirectories(binDir);
        Path rescriptExe = binDir.resolve("rescript.exe");
        Files.writeString(rescriptExe, scriptBody, StandardCharsets.UTF_8);
        assertTrue(rescriptExe.toFile().setExecutable(true));

        return tempDir;
    }

    private static void deleteRecursively(@NotNull Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        }
    }

    private static List<String> readLinesQuietly(@NotNull Path file) {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return List.of();
        }
    }

    @Test
    public void testFirstTabAndAlreadyOpenEditorSaveTriggersBuild() throws IOException {
        String script = """
                #!/bin/sh
                if [ "$1" = "-V" ]; then
                  echo "rescript 12.3.1"
                  exit 0
                fi
                echo "$1" >> invocations.log
                exit 0
                """;
        Path tempDir = createStubProject("rescript-rebuild-first-tab", script);
        VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(rootVf);
        rootVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), rootVf);
        try {
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            myFixture.openFileInEditor(srcVf);
            OREditorTracker.ensureInitialized(getProject());

            Document doc = FileDocumentManager.getInstance().getDocument(srcVf);
            assertNotNull(doc);
            WriteCommandAction.runWriteCommandAction(getProject(), () -> doc.setText("let x = 2\n"));
            FileDocumentManager.getInstance().saveDocument(doc);

            Path logFile = tempDir.resolve("invocations.log");
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for save-triggered build on first tab",
                    () -> !readLinesQuietly(logFile).isEmpty() && getProject().getService(ResCompiler.class).isAvailable(),
                    15);

            List<String> invocations = readLinesQuietly(logFile);
            assertEquals("Save on first tab should trigger exactly one debounced build", List.of("build"), invocations);
        } finally {
            FileEditorManager.getInstance(getProject()).closeFile(Objects.requireNonNull(rootVf.findFileByRelativePath("src/App.res")));
            PsiTestUtil.removeContentEntry(getModule(), rootVf);
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testRapidSavesWhileBuildRunningCoalesceIntoSingleFollowUpBuild() throws IOException {
        String script = """
                #!/bin/sh
                if [ "$1" = "-V" ]; then
                  echo "rescript 12.3.1"
                  exit 0
                fi
                echo "$1" >> invocations.log
                if [ ! -f first_done ]; then
                  touch first_started
                  while [ ! -f release_first ]; do
                    sleep 0.02
                  done
                  touch first_done
                fi
                exit 0
                """;
        Path tempDir = createStubProject("rescript-rebuild-coalesce", script);
        try {
            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            ResCompiler compiler = getProject().getService(ResCompiler.class);
            AtomicBoolean firstDone = new AtomicBoolean(false);
            AtomicInteger followUpCallbacks = new AtomicInteger(0);

            compiler.run(srcVf, CliType.Rescript.MAKE, _void -> firstDone.set(true));

            Path startedMarker = tempDir.resolve("first_started");
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for first build to start",
                    () -> Files.exists(startedMarker) && !compiler.isAvailable(),
                    15);

            for (int i = 0; i < 5; i++) {
                compiler.run(srcVf, CliType.Rescript.MAKE, _void -> followUpCallbacks.incrementAndGet());
            }

            Files.writeString(tempDir.resolve("release_first"), "go", StandardCharsets.UTF_8);

            Path logFile = tempDir.resolve("invocations.log");
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for coalesced follow-up build",
                    () -> firstDone.get() && followUpCallbacks.get() == 5 && compiler.isAvailable() && readLinesQuietly(logFile).size() >= 2,
                    15);

            List<String> invocations = readLinesQuietly(logFile);
            assertEquals("5 concurrent MAKE requests while building must coalesce into 1 follow-up build (2 total)", List.of("build", "build"), invocations);
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testExternalVfsBurstModificationTriggersDebouncedRebuildWithinBudget() throws IOException {
        String script = """
                #!/bin/sh
                if [ "$1" = "-V" ]; then
                  echo "rescript 12.3.1"
                  exit 0
                fi
                echo "$1" >> invocations.log
                exit 0
                """;
        Path tempDir = createStubProject("rescript-rebuild-vfs-burst", script);
        for (int i = 0; i < 10; i++) {
            Files.writeString(tempDir.resolve("src/Mod" + i + ".res"), "let v = " + i + "\n", StandardCharsets.UTF_8);
        }

        VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(rootVf);
        rootVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), rootVf);
        try {
            Path logFile = tempDir.resolve("invocations.log");
            assertFalse("No build should have run before modifications", Files.exists(logFile));

            long burstStartMs = System.currentTimeMillis();
            for (int i = 0; i < 10; i++) {
                Files.writeString(tempDir.resolve("src/Mod" + i + ".res"), "let v = " + (i + 100) + "\n", StandardCharsets.UTF_8);
            }
            long burstEndMs = System.currentTimeMillis();
            assertTrue("Test setup burst should complete quickly", (burstEndMs - burstStartMs) < 200);

            rootVf.refresh(false, true);
            long refreshDoneMs = System.currentTimeMillis();

            AtomicLong firstBuildObservedMs = new AtomicLong(-1L);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for debounced VFS rebuild",
                    () -> {
                        if (!readLinesQuietly(logFile).isEmpty()) {
                            firstBuildObservedMs.compareAndSet(-1L, System.currentTimeMillis());
                            return getProject().getService(ResCompiler.class).isAvailable();
                        }
                        return false;
                    },
                    15);

            long settleDeadline = System.currentTimeMillis() + 400;
            PlatformTestUtil.waitWithEventsDispatching(
                    "Settle wait",
                    () -> System.currentTimeMillis() >= settleDeadline,
                    5);

            List<String> invocations = readLinesQuietly(logFile);
            int buildCount = invocations.size();
            long debounceLatencyMs = firstBuildObservedMs.get() - refreshDoneMs;

            System.out.printf("VFS 10-file burst: buildCount=%d, debounceLatencyMs=%d ms%n", buildCount, debounceLatencyMs);

            assertTrue("Expected at least 1 build for 10-file VFS burst, got " + buildCount, buildCount >= 1);
            assertTrue("Expected at most 2 builds for 10-file VFS burst, got " + buildCount, buildCount <= 2);
            assertTrue("Expected debounce latency <= 500 ms, got " + debounceLatencyMs + " ms", debounceLatencyMs <= 500);
        } finally {
            PsiTestUtil.removeContentEntry(getModule(), rootVf);
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testExternalVfsCreateDeleteAndConfigChangeTriggerRebuild() throws IOException {
        String script = """
                #!/bin/sh
                if [ "$1" = "-V" ]; then
                  echo "rescript 12.3.1"
                  exit 0
                fi
                echo "$1" >> invocations.log
                exit 0
                """;
        Path tempDir = createStubProject("rescript-rebuild-vfs-ops", script);
        VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(rootVf);
        rootVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), rootVf);
        try {
            Path logFile = tempDir.resolve("invocations.log");
            ResCompiler compiler = getProject().getService(ResCompiler.class);

            // 1. Create a new .res file externally
            Path created = Files.writeString(tempDir.resolve("src/Added.res"), "let added = 1\n", StandardCharsets.UTF_8);
            rootVf.refresh(false, true);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for build after .res create",
                    () -> readLinesQuietly(logFile).size() >= 1 && compiler.isAvailable(),
                    15);
            int afterCreate = readLinesQuietly(logFile).size();

            // 2. Delete the .res file externally
            Files.delete(created);
            rootVf.refresh(false, true);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for build after .res delete",
                    () -> readLinesQuietly(logFile).size() > afterCreate && compiler.isAvailable(),
                    15);
            int afterDelete = readLinesQuietly(logFile).size();

            // 3. Modify rescript.json externally
            Files.writeString(tempDir.resolve("rescript.json"), RESCRIPT_JSON + "\n", StandardCharsets.UTF_8);
            rootVf.refresh(false, true);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for build after rescript.json edit",
                    () -> readLinesQuietly(logFile).size() > afterDelete && compiler.isAvailable(),
                    15);
        } finally {
            PsiTestUtil.removeContentEntry(getModule(), rootVf);
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testDisabledSettingsSuppressesRebuilds() throws IOException {
        String script = """
                #!/bin/sh
                if [ "$1" = "-V" ]; then
                  echo "rescript 12.3.1"
                  exit 0
                fi
                echo "$1" >> invocations.log
                exit 0
                """;
        Path tempDir = createStubProject("rescript-rebuild-disabled", script);
        VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(rootVf);
        rootVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), rootVf);

        ORSettings settings = getProject().getService(ORSettings.class);
        boolean previous = settings.isBsEnabled();
        settings.setBsEnabled(false);
        try {
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            ResCompiler compiler = getProject().getService(ResCompiler.class);
            compiler.run(srcVf, CliType.Rescript.MAKE, null);
            compiler.scheduleRebuild(srcVf);

            Files.writeString(tempDir.resolve("src/App.res"), "let x = 99\n", StandardCharsets.UTF_8);
            rootVf.refresh(false, true);

            long waitUntil = System.currentTimeMillis() + 350;
            PlatformTestUtil.waitWithEventsDispatching(
                    "Wait for potential unwanted build",
                    () -> System.currentTimeMillis() >= waitUntil,
                    5);

            Path logFile = tempDir.resolve("invocations.log");
            assertTrue("Expected zero builds when ORSettings.isBsEnabled() is false", readLinesQuietly(logFile).isEmpty());
        } finally {
            settings.setBsEnabled(previous);
            PsiTestUtil.removeContentEntry(getModule(), rootVf);
            deleteRecursively(tempDir);
        }
    }
}
