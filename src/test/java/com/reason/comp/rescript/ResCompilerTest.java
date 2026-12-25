package com.reason.comp.rescript;

import com.intellij.execution.filters.*;
import com.intellij.openapi.actionSystem.*;
import com.intellij.openapi.actionSystem.impl.*;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.intellij.testFramework.*;
import com.reason.comp.*;
import com.reason.ide.*;
import com.reason.ide.console.*;
import com.reason.ide.console.rescript.*;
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
public class ResCompilerTest extends ORBasePlatformTestCase {

    private static final String RESCRIPT_JSON = """
            {
              "name": "single-pkg-test",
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

    @Test
    public void testRunBuildAndCleanWithNullConsoleViewRefreshesVfsAndResetsAvailability() throws IOException {
        String script = """
                #!/bin/sh
                echo "$1" >> invocations.log
                if [ "$1" = "build" ]; then
                  mkdir -p lib/bs
                  echo '{"version":"12.3.1"}' > lib/bs/compiler-info.json
                  exit 0
                fi
                if [ "$1" = "clean" ]; then
                  rm -rf lib/bs
                  exit 0
                fi
                exit 1
                """;
        Path tempDir = createStubProject("rescript-compiler-null-console", script);
        try {
            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            assertNull(
                    "Rescript tool window ConsoleView should be null in fresh session",
                    getProject().getService(ORToolWindowManager.class).getConsoleView(RescriptToolWindowFactory.ID));

            ResCompiler compiler = getProject().getService(ResCompiler.class);

            AtomicBoolean buildDone = new AtomicBoolean(false);
            AtomicBoolean availableInBuildCallback = new AtomicBoolean(false);
            compiler.run(srcVf, CliType.Rescript.MAKE, _void -> {
                availableInBuildCallback.set(compiler.isAvailable());
                buildDone.set(true);
            });
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for rescript build", buildDone::get, 15);

            assertTrue("compiler.isAvailable() must be true inside onProcessTerminated for build", availableInBuildCallback.get());
            assertTrue("compiler.isAvailable() must be true after build", compiler.isAvailable());
            VirtualFile compilerInfoVf = rootVf.findFileByRelativePath("lib/bs/compiler-info.json");
            assertNotNull("lib/bs/compiler-info.json should be visible in VFS immediately after build", compilerInfoVf);

            AtomicBoolean cleanDone = new AtomicBoolean(false);
            AtomicBoolean availableInCleanCallback = new AtomicBoolean(false);
            compiler.run(srcVf, CliType.Rescript.CLEAN, _void -> {
                availableInCleanCallback.set(compiler.isAvailable());
                cleanDone.set(true);
            });
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for rescript clean", cleanDone::get, 15);

            assertTrue("compiler.isAvailable() must be true inside onProcessTerminated for clean", availableInCleanCallback.get());
            assertTrue("compiler.isAvailable() must be true after clean", compiler.isAvailable());
            assertNull("lib/bs should be removed from VFS immediately after clean", rootVf.findFileByRelativePath("lib/bs"));

            List<String> invocations = Files.readAllLines(tempDir.resolve("invocations.log"), StandardCharsets.UTF_8);
            assertEquals(List.of("build", "clean"), invocations);
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testBuildAndResetActionsReEnablePresentationOnTermination() throws IOException {
        String script = "#!/bin/sh\nexit 0\n";
        Path tempDir = createStubProject("rescript-compiler-actions", script);
        try {
            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            myFixture.openFileInEditor(srcVf);
            ResCompiler compiler = getProject().getService(ResCompiler.class);

            DataContext dataContext = SimpleDataContext.getProjectContext(getProject());

            RescriptBuildAction buildAction = new RescriptBuildAction();
            AnActionEvent buildEvent = TestActionEvent.createTestEvent(buildAction, dataContext);
            buildEvent.getPresentation().setEnabled(false);
            buildAction.actionPerformed(buildEvent);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for RescriptBuildAction",
                    () -> compiler.isAvailable() && buildEvent.getPresentation().isEnabled(),
                    15);
            assertTrue("RescriptBuildAction presentation should re-enable after build", buildEvent.getPresentation().isEnabled());

            RescriptResetAction resetAction = new RescriptResetAction();
            AnActionEvent resetEvent = TestActionEvent.createTestEvent(resetAction, dataContext);
            resetEvent.getPresentation().setEnabled(false);
            resetAction.actionPerformed(resetEvent);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for RescriptResetAction",
                    () -> compiler.isAvailable() && resetEvent.getPresentation().isEnabled(),
                    15);
            assertTrue("RescriptResetAction presentation should re-enable after clean", resetEvent.getPresentation().isEnabled());
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testConsoleFilterResolvesRelativeAndAbsolutePaths() throws IOException {
        String script = "#!/bin/sh\nexit 0\n";
        Path tempDir = createStubProject("rescript-console-filter", script);
        try {
            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            ResCompiler compiler = getProject().getService(ResCompiler.class);
            AtomicBoolean done = new AtomicBoolean(false);
            compiler.run(srcVf, CliType.Rescript.MAKE, _void -> done.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for stub run", done::get, 15);

            RescriptConsoleFilter filter = new RescriptConsoleFilter(getProject());

            String relativeLine = "  src/App.res:1:5-10\n";
            Filter.Result relativeResult = filter.applyFilter(relativeLine, relativeLine.length());
            assertNotNull("Relative path should produce a filter result", relativeResult);
            OpenFileHyperlinkInfo relativeLink = extractLink(relativeResult);
            assertNotNull("Relative path should resolve to OpenFileHyperlinkInfo", relativeLink);
            assertHyperlinkLocation(relativeLink, srcVf, 0, 4);

            String dotRelativeLine = "  ./src/App.res:1:2-4\n";
            Filter.Result dotRelativeResult = filter.applyFilter(dotRelativeLine, dotRelativeLine.length());
            assertNotNull(dotRelativeResult);
            OpenFileHyperlinkInfo dotRelativeLink = extractLink(dotRelativeResult);
            assertNotNull(dotRelativeLink);
            assertHyperlinkLocation(dotRelativeLink, srcVf, 0, 1);

            String absoluteLine = "  " + srcVf.getPath() + ":1:3-7\n";
            Filter.Result absoluteResult = filter.applyFilter(absoluteLine, absoluteLine.length());
            assertNotNull("Absolute path should produce a filter result", absoluteResult);
            OpenFileHyperlinkInfo absoluteLink = extractLink(absoluteResult);
            assertNotNull("Absolute path should resolve to OpenFileHyperlinkInfo", absoluteLink);
            assertHyperlinkLocation(absoluteLink, srcVf, 0, 2);
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testDispatchOverheadMedianOver50Runs() throws IOException {
        String script = "#!/bin/sh\nexit 0\n";
        Path tempDir = createStubProject("rescript-compiler-perf", script);
        try {
            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile srcVf = rootVf.findFileByRelativePath("src/App.res");
            assertNotNull(srcVf);

            ResCompiler compiler = getProject().getService(ResCompiler.class);

            // Warmup
            for (int i = 0; i < 5; i++) {
                AtomicBoolean done = new AtomicBoolean(false);
                compiler.run(srcVf, CliType.Rescript.MAKE, _void -> done.set(true));
                PlatformTestUtil.waitWithEventsDispatching("Warmup timed out", done::get, 15);
            }

            int runs = 50;
            double[] samplesMs = new double[runs];
            for (int i = 0; i < runs; i++) {
                AtomicBoolean done = new AtomicBoolean(false);
                long startNs = System.nanoTime();
                compiler.run(srcVf, CliType.Rescript.MAKE, _void -> done.set(true));
                long dispatchNs = System.nanoTime() - startNs;
                samplesMs[i] = dispatchNs / 1_000_000.0;
                PlatformTestUtil.waitWithEventsDispatching("Perf run " + i + " timed out", done::get, 15);
            }

            Arrays.sort(samplesMs);
            double medianMs = (samplesMs[runs / 2 - 1] + samplesMs[runs / 2]) / 2.0;
            System.out.printf("ResCompiler.run() dispatch overhead median over %d runs: %.3f ms (p95=%.3f ms)%n",
                    runs, medianMs, samplesMs[(int) (runs * 0.95)]);
            assertTrue("Expected median dispatch overhead < 25 ms, got " + medianMs + " ms", medianMs < 25.0);
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static @Nullable OpenFileHyperlinkInfo extractLink(@NotNull Filter.Result result) {
        for (Filter.ResultItem item : result.getResultItems()) {
            if (item.getHyperlinkInfo() instanceof OpenFileHyperlinkInfo link) {
                return link;
            }
        }
        return null;
    }

    private static void assertHyperlinkLocation(
            @NotNull OpenFileHyperlinkInfo link,
            @NotNull VirtualFile expectedFile,
            int expectedLine,
            int expectedColumn) {
        OpenFileDescriptor descriptor = link.getDescriptor();
        assertNotNull(descriptor);
        assertEquals(expectedFile, descriptor.getFile());
        int actualLine;
        int actualColumn;
        if (descriptor.getLine() >= 0) {
            actualLine = descriptor.getLine();
            actualColumn = descriptor.getColumn();
        } else {
            int offset = descriptor.getOffset();
            assertTrue("Expected valid offset, got: " + offset, offset >= 0);
            Document doc = FileDocumentManager.getInstance().getDocument(expectedFile);
            assertNotNull(doc);
            actualLine = doc.getLineNumber(offset);
            actualColumn = offset - doc.getLineStartOffset(actualLine);
        }
        assertEquals(expectedLine, actualLine);
        assertEquals(expectedColumn, actualColumn);
    }
}
