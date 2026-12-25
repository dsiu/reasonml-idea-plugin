package com.reason.comp.rescript;

import com.intellij.execution.filters.*;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.intellij.psi.*;
import com.intellij.testFramework.*;
import com.reason.comp.*;
import com.reason.ide.*;
import com.reason.ide.annotations.*;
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
public class ResMonorepoBuildTest extends ORBasePlatformTestCase {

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

    private static @Nullable OpenFileHyperlinkInfo extractLink(@NotNull Filter.Result result) {
        for (Filter.ResultItem item : result.getResultItems()) {
            if (item.getHyperlinkInfo() instanceof OpenFileHyperlinkInfo link) {
                return link;
            }
        }
        return null;
    }

    @Test
    public void testV12MonorepoRootDetectionAndSinglePackageNonRegression() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        VirtualFile rootConfig = myFixture.addFileToProject("mono/rescript.json",
                "{\"name\": \"mono-root\", \"dependencies\": [\"shared\", \"app\"]}").getVirtualFile();
        myFixture.addFileToProject("mono/node_modules/" + platformPkg + "/bin/rescript.exe", "");
        myFixture.addFileToProject("mono/packages/shared/rescript.json", "{\"name\": \"shared\"}");
        VirtualFile sharedSrc = myFixture.addFileToProject("mono/packages/shared/src/Shared.res", "let x = 1").getVirtualFile();
        myFixture.addFileToProject("mono/packages/app/rescript.json", "{\"name\": \"app\", \"dependencies\": [\"shared\"]}");
        VirtualFile appSrc = myFixture.addFileToProject("mono/packages/app/src/App.res", "let y = Shared.x").getVirtualFile();

        assertEquals(rootConfig, ResPlatform.findBuildRootConfig(getProject(), sharedSrc));
        assertEquals(rootConfig, ResPlatform.findBuildRootConfig(getProject(), appSrc));
        assertEquals(rootConfig, ResPlatform.findBuildRootConfig(getProject(), rootConfig));

        // Transitive workspace root: root lists only leaf package "leaf-app"
        VirtualFile transitiveRoot = myFixture.addFileToProject("mono2/rescript.json",
                "{\"name\": \"mono2-root\", \"dependencies\": [\"leaf-app\"]}").getVirtualFile();
        myFixture.addFileToProject("mono2/node_modules/" + platformPkg + "/bin/rescript.exe", "");
        myFixture.addFileToProject("mono2/packages/core/rescript.json", "{\"name\": \"core-lib\"}");
        VirtualFile coreSrc = myFixture.addFileToProject("mono2/packages/core/src/Core.res", "let c = 1").getVirtualFile();
        myFixture.addFileToProject("mono2/packages/leaf/rescript.json", "{\"name\": \"leaf-app\", \"dependencies\": [\"core-lib\"]}");

        assertEquals(transitiveRoot, ResPlatform.findBuildRootConfig(getProject(), coreSrc));

        // Single-package project returns its own config
        VirtualFile singleConfig = myFixture.addFileToProject("single/rescript.json", "{\"name\": \"single-app\"}").getVirtualFile();
        myFixture.addFileToProject("single/node_modules/" + platformPkg + "/bin/rescript.exe", "");
        VirtualFile singleSrc = myFixture.addFileToProject("single/src/Main.res", "let a = 1").getVirtualFile();
        assertEquals(singleConfig, ResPlatform.findBuildRootConfig(getProject(), singleSrc));

        // Unrelated ancestor config without workspace dependencies is not treated as monorepo root
        myFixture.addFileToProject("unrelated/rescript.json", "{\"name\": \"parent-standalone\", \"dependencies\": []}");
        myFixture.addFileToProject("unrelated/node_modules/" + platformPkg + "/bin/rescript.exe", "");
        VirtualFile nestedConfig = myFixture.addFileToProject("unrelated/examples/demo/rescript.json", "{\"name\": \"demo\"}").getVirtualFile();
        VirtualFile nestedSrc = myFixture.addFileToProject("unrelated/examples/demo/src/Demo.res", "let d = 1").getVirtualFile();
        assertEquals(nestedConfig, ResPlatform.findBuildRootConfig(getProject(), nestedSrc));
    }

    @Test
    public void testV10V11PinnedDependenciesReverseTriggeringAndCycleGuard() throws IOException {
        String hostOs = ORPlatform.getOsPrefix();
        assertNotNull("Host OS prefix should be detected", hostOs);

        Path tempDir = Files.createTempDirectory("rescript-v11-pinned").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());

        Path logFile = tempDir.resolve("builds.log");
        Path legacyBin = tempDir.resolve("node_modules/rescript").resolve(hostOs).resolve("rescript");
        Files.createDirectories(legacyBin.getParent());
        Files.writeString(legacyBin,
                "#!/bin/sh\n" +
                        "if [ \"$1\" = \"-V\" ]; then echo 'ReScript 11.1.4'; exit 0; fi\n" +
                        "echo \"$(basename \"$PWD\"):$1\" >> \"" + logFile + "\"\n" +
                        "exit 0\n",
                StandardCharsets.UTF_8);
        assertTrue(legacyBin.toFile().setExecutable(true));

        Files.createDirectories(tempDir.resolve("packages/shared/src"));
        Files.writeString(tempDir.resolve("packages/shared/rescript.json"), "{\"name\": \"shared\"}", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("packages/shared/src/Shared.res"), "let x = 1\n", StandardCharsets.UTF_8);

        Files.createDirectories(tempDir.resolve("packages/app/src"));
        Files.writeString(tempDir.resolve("packages/app/rescript.json"),
                "{\"name\": \"app\", \"dependencies\": [\"shared\"], \"pinned-dependencies\": [\"shared\"]}",
                StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("packages/app/src/App.res"), "let y = Shared.x\n", StandardCharsets.UTF_8);

        // Cyclic pair cycA <-> cycB
        Files.createDirectories(tempDir.resolve("packages/cycA/src"));
        Files.writeString(tempDir.resolve("packages/cycA/rescript.json"),
                "{\"name\": \"cycA\", \"pinned-dependencies\": [\"cycB\"]}", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("packages/cycA/src/A.res"), "let a = 1\n", StandardCharsets.UTF_8);

        Files.createDirectories(tempDir.resolve("packages/cycB/src"));
        Files.writeString(tempDir.resolve("packages/cycB/rescript.json"),
                "{\"name\": \"cycB\", \"pinned-dependencies\": [\"cycA\"]}", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("packages/cycB/src/B.res"), "let b = 1\n", StandardCharsets.UTF_8);

        VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(rootVf);
        rootVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), rootVf);
        try {
            VirtualFile sharedConfig = rootVf.findFileByRelativePath("packages/shared/rescript.json");
            VirtualFile sharedSrc = rootVf.findFileByRelativePath("packages/shared/src/Shared.res");
            VirtualFile appConfig = rootVf.findFileByRelativePath("packages/app/rescript.json");
            VirtualFile cycASrc = rootVf.findFileByRelativePath("packages/cycA/src/A.res");
            assertNotNull(sharedConfig);
            assertNotNull(sharedSrc);
            assertNotNull(appConfig);
            assertNotNull(cycASrc);

            assertFalse("Legacy v11 binary must not be detected as v12", ResPlatform.isV12Rescript(getProject(), sharedConfig));
            assertEquals(sharedConfig, ResPlatform.findBuildRootConfig(getProject(), sharedSrc));
            assertEquals(List.of(appConfig), ResPlatform.findDependentPinnedConfigs(getProject(), sharedConfig));

            ResCompiler compiler = getProject().getService(ResCompiler.class);
            compiler.run(sharedSrc, CliType.Rescript.MAKE, null);

            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for shared + dependent app builds",
                    () -> readLinesQuietly(logFile).size() >= 2 && compiler.isAvailable(),
                    15);

            assertEquals(List.of("shared:build", "app:build"), readLinesQuietly(logFile));

            // Cyclic pinned dependencies must build each package once and terminate
            Files.deleteIfExists(logFile);
            compiler.run(cycASrc, CliType.Rescript.MAKE, null);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for cyclic pinned builds",
                    () -> readLinesQuietly(logFile).size() >= 2 && compiler.isAvailable(),
                    15);

            long settleUntil = System.currentTimeMillis() + 300;
            PlatformTestUtil.waitWithEventsDispatching("Settle cyclic builds", () -> System.currentTimeMillis() >= settleUntil, 5);
            assertEquals(List.of("cycA:build", "cycB:build"), readLinesQuietly(logFile));
        } finally {
            PsiTestUtil.removeContentEntry(getModule(), rootVf);
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testPerRootBuildSerializationAllowsConcurrentDistinctRoots() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        Path tempDir = Files.createTempDirectory("rescript-per-root").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());

        Path rootA = tempDir.resolve("rootA");
        Path rootB = tempDir.resolve("rootB");
        Files.createDirectories(rootA.resolve("src"));
        Files.createDirectories(rootB.resolve("src"));
        Files.writeString(rootA.resolve("rescript.json"), "{\"name\": \"root-a\"}", StandardCharsets.UTF_8);
        Files.writeString(rootB.resolve("rescript.json"), "{\"name\": \"root-b\"}", StandardCharsets.UTF_8);
        Files.writeString(rootA.resolve("src/A.res"), "let a = 1\n", StandardCharsets.UTF_8);
        Files.writeString(rootB.resolve("src/B.res"), "let b = 1\n", StandardCharsets.UTF_8);

        Path binA = rootA.resolve("node_modules").resolve(platformPkg).resolve("bin/rescript.exe");
        Files.createDirectories(binA.getParent());
        Files.writeString(binA,
                "#!/bin/sh\n" +
                        "if [ \"$1\" = \"-V\" ]; then echo 'rescript 12.3.1'; exit 0; fi\n" +
                        "echo \"$1\" >> invocations.log\n" +
                        "if [ ! -f first_done ]; then\n" +
                        "  touch started\n" +
                        "  while [ ! -f release ]; do sleep 0.02; done\n" +
                        "  touch first_done\n" +
                        "fi\n" +
                        "exit 0\n",
                StandardCharsets.UTF_8);
        assertTrue(binA.toFile().setExecutable(true));

        Path binB = rootB.resolve("node_modules").resolve(platformPkg).resolve("bin/rescript.exe");
        Files.createDirectories(binB.getParent());
        Files.writeString(binB,
                "#!/bin/sh\n" +
                        "echo \"$1\" >> invocations.log\n" +
                        "exit 0\n",
                StandardCharsets.UTF_8);
        assertTrue(binB.toFile().setExecutable(true));

        try {
            VirtualFile rootAVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(rootA);
            VirtualFile rootBVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(rootB);
            assertNotNull(rootAVf);
            assertNotNull(rootBVf);
            rootAVf.refresh(false, true);
            rootBVf.refresh(false, true);

            VirtualFile srcA = rootAVf.findFileByRelativePath("src/A.res");
            VirtualFile srcB = rootBVf.findFileByRelativePath("src/B.res");
            assertNotNull(srcA);
            assertNotNull(srcB);

            ResCompiler compiler = getProject().getService(ResCompiler.class);
            AtomicBoolean rootADone = new AtomicBoolean(false);
            AtomicBoolean rootBDone = new AtomicBoolean(false);

            compiler.run(srcA, CliType.Rescript.MAKE, _v -> rootADone.set(true));
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for rootA to start",
                    () -> Files.exists(rootA.resolve("started")) && !compiler.isAvailable(),
                    15);

            // While rootA is blocked, rootB must run and finish independently
            compiler.run(srcB, CliType.Rescript.MAKE, _v -> rootBDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching(
                    "rootB should complete while rootA is still blocked",
                    rootBDone::get,
                    15);
            assertFalse("rootA should still be blocked", rootADone.get());

            // Queue two more builds on rootA; they must coalesce into 1 follow-up build
            AtomicInteger followUps = new AtomicInteger(0);
            compiler.run(srcA, CliType.Rescript.MAKE, _v -> followUps.incrementAndGet());
            compiler.run(srcA, CliType.Rescript.MAKE, _v -> followUps.incrementAndGet());

            Files.writeString(rootA.resolve("release"), "go", StandardCharsets.UTF_8);

            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for rootA and coalesced follow-up",
                    () -> rootADone.get() && followUps.get() == 2 && compiler.isAvailable(),
                    15);

            assertEquals(List.of("build", "build"), readLinesQuietly(rootA.resolve("invocations.log")));
            assertEquals(List.of("build"), readLinesQuietly(rootB.resolve("invocations.log")));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testCompilerArgsCacheInvalidationUnderMonorepoRoot() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        Path tempDir = Files.createTempDirectory("rescript-cache-invalidation").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());

        Path argsLog = tempDir.resolve("compiler-args.log");
        String stubScript = "#!/bin/sh\n" +
                "if [ \"$1\" = \"compiler-args\" ]; then\n" +
                "  echo \"$(basename \"$PWD\"):$2\" >> \"" + argsLog + "\"\n" +
                "  echo '{\"compiler_args\":[\"-bs-package-name\",\"pkg\",\"src/File.ast\"]}'\n" +
                "  exit 0\n" +
                "fi\n" +
                "exit 0\n";

        Path monoRoot = tempDir.resolve("mono");
        Path binMono = monoRoot.resolve("node_modules").resolve(platformPkg).resolve("bin");
        Files.createDirectories(binMono);
        Path resMono = binMono.resolve("rescript.exe");
        Path bscMono = binMono.resolve("bsc.exe");
        Files.writeString(resMono, stubScript, StandardCharsets.UTF_8);
        Files.writeString(bscMono, "#!/bin/sh\nexit 0\n", StandardCharsets.UTF_8);
        assertTrue(resMono.toFile().setExecutable(true));
        assertTrue(bscMono.toFile().setExecutable(true));

        Files.writeString(monoRoot.resolve("rescript.json"), "{\"name\":\"mono\",\"dependencies\":[\"shared\",\"app\"]}", StandardCharsets.UTF_8);
        Files.createDirectories(monoRoot.resolve("packages/shared/src"));
        Files.createDirectories(monoRoot.resolve("packages/shared/lib/bs"));
        Files.writeString(monoRoot.resolve("packages/shared/rescript.json"), "{\"name\":\"shared\"}", StandardCharsets.UTF_8);
        Files.writeString(monoRoot.resolve("packages/shared/lib/bs/compiler-info.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(monoRoot.resolve("packages/shared/src/Shared.res"), "let s = 1\n", StandardCharsets.UTF_8);

        Files.createDirectories(monoRoot.resolve("packages/app/src"));
        Files.createDirectories(monoRoot.resolve("packages/app/lib/bs"));
        Files.writeString(monoRoot.resolve("packages/app/rescript.json"), "{\"name\":\"app\",\"dependencies\":[\"shared\"]}", StandardCharsets.UTF_8);
        Files.writeString(monoRoot.resolve("packages/app/lib/bs/compiler-info.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(monoRoot.resolve("packages/app/src/App.res"), "let a = 1\n", StandardCharsets.UTF_8);

        // Unrelated external package outside monoRoot
        Path externalRoot = tempDir.resolve("external");
        Path binExt = externalRoot.resolve("node_modules").resolve(platformPkg).resolve("bin");
        Files.createDirectories(binExt);
        Path resExt = binExt.resolve("rescript.exe");
        Path bscExt = binExt.resolve("bsc.exe");
        Files.writeString(resExt, stubScript, StandardCharsets.UTF_8);
        Files.writeString(bscExt, "#!/bin/sh\nexit 0\n", StandardCharsets.UTF_8);
        assertTrue(resExt.toFile().setExecutable(true));
        assertTrue(bscExt.toFile().setExecutable(true));

        Files.createDirectories(externalRoot.resolve("src"));
        Files.createDirectories(externalRoot.resolve("lib/bs"));
        Files.writeString(externalRoot.resolve("rescript.json"), "{\"name\":\"ext\"}", StandardCharsets.UTF_8);
        Files.writeString(externalRoot.resolve("lib/bs/compiler-info.json"), "{}", StandardCharsets.UTF_8);
        Files.writeString(externalRoot.resolve("src/Ext.res"), "let e = 1\n", StandardCharsets.UTF_8);

        VirtualFile tempVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(tempVf);
        tempVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), tempVf);
        try {
            VirtualFile sharedVf = tempVf.findFileByRelativePath("mono/packages/shared/src/Shared.res");
            VirtualFile appVf = tempVf.findFileByRelativePath("mono/packages/app/src/App.res");
            VirtualFile extVf = tempVf.findFileByRelativePath("external/src/Ext.res");
            assertNotNull(sharedVf);
            assertNotNull(appVf);
            assertNotNull(extVf);

            PsiFile sharedPsi = PsiManager.getInstance(getProject()).findFile(sharedVf);
            PsiFile appPsi = PsiManager.getInstance(getProject()).findFile(appVf);
            PsiFile extPsi = PsiManager.getInstance(getProject()).findFile(extVf);
            assertNotNull(sharedPsi);
            assertNotNull(appPsi);
            assertNotNull(extPsi);

            ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
            ResResolvedCompiler sharedCompiler = (ResResolvedCompiler) compilerManager.getCompiler(sharedVf);
            ResResolvedCompiler appCompiler = (ResResolvedCompiler) compilerManager.getCompiler(appVf);
            ResResolvedCompiler extCompiler = (ResResolvedCompiler) compilerManager.getCompiler(extVf);
            assertNotNull(sharedCompiler);
            assertNotNull(appCompiler);
            assertNotNull(extCompiler);

            myFixture.openFileInEditor(sharedVf);
            Editor editor = myFixture.getEditor();

            assertNotNull(ResErrorAnnotator.collectInformation(sharedCompiler, editor, sharedPsi));
            assertNotNull(ResErrorAnnotator.collectInformation(appCompiler, editor, appPsi));
            assertNotNull(ResErrorAnnotator.collectInformation(extCompiler, editor, extPsi));
            assertEquals(3, readLinesQuietly(argsLog).size());

            // Second call hits cache for all three
            assertNotNull(ResErrorAnnotator.collectInformation(sharedCompiler, editor, sharedPsi));
            assertNotNull(ResErrorAnnotator.collectInformation(appCompiler, editor, appPsi));
            assertNotNull(ResErrorAnnotator.collectInformation(extCompiler, editor, extPsi));
            assertEquals(3, readLinesQuietly(argsLog).size());

            // Invalidate under monoRoot: shared and app must re-fetch, external stays cached
            ResErrorAnnotator.invalidateCompilerArgsCacheUnder(monoRoot.toString());

            assertNotNull(ResErrorAnnotator.collectInformation(sharedCompiler, editor, sharedPsi));
            assertNotNull(ResErrorAnnotator.collectInformation(appCompiler, editor, appPsi));
            assertNotNull(ResErrorAnnotator.collectInformation(extCompiler, editor, extPsi));
            List<String> lines = readLinesQuietly(argsLog);
            assertEquals(5, lines.size());
            assertEquals("shared:src/Shared.res", lines.get(3));
            assertEquals("app:src/App.res", lines.get(4));
        } finally {
            PsiTestUtil.removeContentEntry(getModule(), tempVf);
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testRealRescriptV12LiveMonorepoBuildBreakFixCycle() throws IOException {
        Path protoNodeModules = resolveV12ProtoNodeModules();
        if (protoNodeModules == null) {
            return;
        }
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        Path platformSrc = protoNodeModules.resolve(platformPkg);
        Path runtimeSrc = protoNodeModules.resolve("@rescript/runtime");
        Path rescriptPkgSrc = protoNodeModules.resolve("rescript");
        if (!Files.isDirectory(platformSrc) || !Files.isDirectory(runtimeSrc)) {
            return;
        }

        Path tempDir = Files.createTempDirectory("rescript-v12-live-monorepo").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), protoNodeModules.toRealPath().toString());

        Files.writeString(tempDir.resolve("rescript.json"), """
                {
                  "name": "mono-root",
                  "sources": [],
                  "package-specs": [{ "module": "esmodule", "in-source": true }],
                  "suffix": ".res.mjs",
                  "dependencies": ["shared", "app"]
                }
                """, StandardCharsets.UTF_8);

        Path sharedDir = tempDir.resolve("packages/shared");
        Files.createDirectories(sharedDir.resolve("src"));
        Files.writeString(sharedDir.resolve("rescript.json"), """
                {
                  "name": "shared",
                  "sources": [{ "dir": "src", "subdirs": true }],
                  "package-specs": [{ "module": "esmodule", "in-source": true }],
                  "suffix": ".res.mjs"
                }
                """, StandardCharsets.UTF_8);
        Path sharedFile = sharedDir.resolve("src/Shared.res");
        Files.writeString(sharedFile, "let greet = (name: string) => \"Hello \" ++ name\n", StandardCharsets.UTF_8);

        Path appDir = tempDir.resolve("packages/app");
        Files.createDirectories(appDir.resolve("src"));
        Files.writeString(appDir.resolve("rescript.json"), """
                {
                  "name": "app",
                  "sources": [{ "dir": "src", "subdirs": true }],
                  "package-specs": [{ "module": "esmodule", "in-source": true }],
                  "suffix": ".res.mjs",
                  "dependencies": ["shared"]
                }
                """, StandardCharsets.UTF_8);
        Path appFile = appDir.resolve("src/App.res");
        Files.writeString(appFile, "let message = Shared.greet(\"world\")\n", StandardCharsets.UTF_8);

        Path nmRescriptScope = tempDir.resolve("node_modules/@rescript");
        Files.createDirectories(nmRescriptScope);
        Files.createSymbolicLink(nmRescriptScope.resolve(platformSrc.getFileName()), platformSrc);
        Files.createSymbolicLink(nmRescriptScope.resolve("runtime"), runtimeSrc);
        if (Files.isDirectory(rescriptPkgSrc)) {
            Files.createSymbolicLink(tempDir.resolve("node_modules/rescript"), rescriptPkgSrc);
        }
        Files.createSymbolicLink(tempDir.resolve("node_modules/shared"), sharedDir);
        Files.createSymbolicLink(tempDir.resolve("node_modules/app"), appDir);

        VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
        assertNotNull(rootVf);
        rootVf.refresh(false, true);
        PsiTestUtil.addContentRoot(getModule(), rootVf);
        try {
            VirtualFile rootConfigVf = rootVf.findChild("rescript.json");
            VirtualFile sharedVf = rootVf.findFileByRelativePath("packages/shared/src/Shared.res");
            VirtualFile appVf = rootVf.findFileByRelativePath("packages/app/src/App.res");
            assertNotNull(rootConfigVf);
            assertNotNull(sharedVf);
            assertNotNull(appVf);

            assertEquals(rootConfigVf, ResPlatform.findBuildRootConfig(getProject(), sharedVf));
            assertEquals(rootConfigVf, ResPlatform.findBuildRootConfig(getProject(), appVf));

            ResCompiler compiler = getProject().getService(ResCompiler.class);

            // 1. Clean then build from monorepo root
            AtomicBoolean cleanDone = new AtomicBoolean(false);
            compiler.run(sharedVf, CliType.Rescript.CLEAN, _v -> cleanDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for monorepo clean", cleanDone::get, 30);

            AtomicBoolean buildDone = new AtomicBoolean(false);
            compiler.run(sharedVf, CliType.Rescript.MAKE, _v -> buildDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for monorepo initial build", buildDone::get, 30);

            assertNotNull("packages/shared/lib/bs should be refreshed in VFS",
                    rootVf.findFileByRelativePath("packages/shared/lib/bs"));
            assertNotNull("packages/app/lib/bs/compiler-info.json should be refreshed in VFS",
                    rootVf.findFileByRelativePath("packages/app/lib/bs/compiler-info.json"));
            assertTrue("Shared.res.mjs should be emitted", Files.exists(sharedDir.resolve("src/Shared.res.mjs")));
            assertTrue("App.res.mjs should be emitted", Files.exists(appDir.resolve("src/App.res.mjs")));

            ORErrorAnnotator.AnnotationResult cleanResult = annotateFile(appVf);
            assertNotNull(cleanResult);
            assertTrue("Expected zero errors on initial build, got: " + cleanResult.outputInfo(),
                    cleanResult.outputInfo().stream().noneMatch(info -> info.isError));

            // 2. Break Shared.res signature to cause a type error in App.res
            Files.writeString(sharedFile, "let greet = (count: int) => count + 1\n", StandardCharsets.UTF_8);
            sharedVf.refresh(false, false);

            AtomicBoolean brokenBuildDone = new AtomicBoolean(false);
            compiler.run(sharedVf, CliType.Rescript.MAKE, _v -> brokenBuildDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for broken monorepo rebuild", brokenBuildDone::get, 30);

            ORErrorAnnotator.AnnotationResult brokenResult = annotateFile(appVf);
            assertNotNull(brokenResult);
            assertTrue("Expected type error in App.res after breaking Shared.res",
                    brokenResult.outputInfo().stream().anyMatch(info -> info.isError));

            // Verify RescriptConsoleFilter resolves monorepo-relative path to App.res
            RescriptConsoleFilter filter = new RescriptConsoleFilter(getProject());
            String errorLine = "  packages/app/src/App.res:1:28-34\n";
            Filter.Result filterResult = filter.applyFilter(errorLine, errorLine.length());
            assertNotNull("Monorepo-relative error line should match filter", filterResult);
            OpenFileHyperlinkInfo link = extractLink(filterResult);
            assertNotNull("Monorepo-relative path should resolve to hyperlink", link);
            assertNotNull(link.getDescriptor());
            assertEquals(appVf, link.getDescriptor().getFile());

            // 3. Fix App.res and rebuild -> zero errors
            Files.writeString(appFile, "let message = Shared.greet(42)\n", StandardCharsets.UTF_8);
            appVf.refresh(false, false);
            FileDocumentManager.getInstance().reloadFiles(appVf);

            AtomicBoolean fixedBuildDone = new AtomicBoolean(false);
            compiler.run(appVf, CliType.Rescript.MAKE, _v -> fixedBuildDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for fixed monorepo rebuild", fixedBuildDone::get, 30);

            ORErrorAnnotator.AnnotationResult fixedResult = annotateFile(appVf);
            assertNotNull(fixedResult);
            assertTrue("Expected zero errors after fixing App.res, got: " + fixedResult.outputInfo(),
                    fixedResult.outputInfo().stream().noneMatch(info -> info.isError));
        } finally {
            PsiTestUtil.removeContentEntry(getModule(), rootVf);
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testFindBuildRootConfigLatencyIn5PackageMonorepo() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        VirtualFile rootConfig = myFixture.addFileToProject("perfmono/rescript.json",
                "{\"name\": \"perf-root\", \"dependencies\": [\"pkg0\", \"pkg1\", \"pkg2\", \"pkg3\", \"pkg4\"]}").getVirtualFile();
        myFixture.addFileToProject("perfmono/node_modules/" + platformPkg + "/bin/rescript.exe", "");
        VirtualFile targetSrc = null;
        for (int i = 0; i < 5; i++) {
            myFixture.addFileToProject("perfmono/packages/pkg" + i + "/rescript.json",
                    "{\"name\": \"pkg" + i + "\"}");
            VirtualFile src = myFixture.addFileToProject("perfmono/packages/pkg" + i + "/src/features/Mod" + i + ".res",
                    "let x = " + i).getVirtualFile();
            if (i == 4) {
                targetSrc = src;
            }
        }
        assertNotNull(targetSrc);

        // Warmup
        for (int i = 0; i < 50; i++) {
            assertEquals(rootConfig, ResPlatform.findBuildRootConfig(getProject(), targetSrc));
        }

        int iterations = 200;
        long startNs = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            assertEquals(rootConfig, ResPlatform.findBuildRootConfig(getProject(), targetSrc));
        }
        long elapsedNs = System.nanoTime() - startNs;
        double avgMs = (elapsedNs / (double) iterations) / 1_000_000.0;
        System.out.printf("ResPlatform.findBuildRootConfig() avg latency over %d runs (5-package monorepo): %.4f ms%n",
                iterations, avgMs);
        assertTrue("Expected avg latency < 20 ms, got " + avgMs + " ms", avgMs < 20.0);
    }

    private @Nullable ORErrorAnnotator.AnnotationResult annotateFile(@NotNull VirtualFile file) {
        PsiFile psiFile = PsiManager.getInstance(getProject()).findFile(file);
        assertNotNull(psiFile);
        ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
        ResResolvedCompiler resolved = (ResResolvedCompiler) compilerManager.getCompiler(file);
        assertNotNull("Expected ResResolvedCompiler for " + file.getPath(), resolved);
        myFixture.openFileInEditor(file);
        Editor editor = myFixture.getEditor();
        ORErrorAnnotator.InitialInfo<ResResolvedCompiler> info = ResErrorAnnotator.collectInformation(resolved, editor, psiFile);
        assertNotNull("Expected InitialInfo from ResErrorAnnotator.collectInformation", info);
        return ResErrorAnnotator.doAnnotate(info);
    }

    private static @Nullable Path resolveV12ProtoNodeModules() {
        String proto = System.getenv("RESCRIPT_V12_PROTO");
        if (proto != null && !proto.isEmpty()) {
            Path nm = Path.of(proto, "node_modules");
            if (Files.isDirectory(nm)) {
                return nm;
            }
        }
        String bin = System.getenv("RESCRIPT_V12_BIN");
        if (bin != null && !bin.isEmpty()) {
            Path p = Path.of(bin).toAbsolutePath();
            // .../node_modules/@rescript/<os>-<arch>/bin -> go up 3 levels to node_modules
            Path nm = p.getParent() != null && p.getParent().getParent() != null
                    ? p.getParent().getParent().getParent()
                    : null;
            if (nm != null && "node_modules".equals(nm.getFileName().toString()) && Files.isDirectory(nm)) {
                return nm;
            }
        }
        return null;
    }
}
