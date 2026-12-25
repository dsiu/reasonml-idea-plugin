package com.reason.ide.js;

import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.reason.comp.*;
import com.reason.ide.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;

@RunWith(JUnit4.class)
public class ORJsLibraryManagerTest extends ORBasePlatformTestCase {

    @Test
    public void testFindConfigFilesMergesAndDeduplicatesRescriptAndBsConfigs() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        String hostOs = ORPlatform.getOsPrefix();
        assertNotNull(platformPkg);
        assertNotNull(hostOs);

        VirtualFile rescriptV12Config = myFixture.addFileToProject("appV12/rescript.json", "{\"name\": \"v12\"}").getVirtualFile();
        myFixture.addFileToProject("appV12/node_modules/" + platformPkg + "/bin/rescript.exe", "");

        VirtualFile bsOnlyConfig = myFixture.addFileToProject("appBs/bsconfig.json", "{\"name\": \"bs\"}").getVirtualFile();
        myFixture.addFileToProject("appBs/node_modules/bs-platform/" + hostOs + "/bsc.exe", "");

        // Shared bsconfig.json with both rescript and bs-platform binaries to exercise deduplication
        VirtualFile sharedConfig = myFixture.addFileToProject("appBoth/bsconfig.json", "{\"name\": \"both\"}").getVirtualFile();
        myFixture.addFileToProject("appBoth/node_modules/rescript/" + hostOs + "/bsc", "");
        myFixture.addFileToProject("appBoth/node_modules/bs-platform/" + hostOs + "/bsc.exe", "");

        List<VirtualFile> found = ORJsLibraryManager.findConfigFiles(getProject());
        assertTrue(found.contains(rescriptV12Config));
        assertTrue(found.contains(bsOnlyConfig));
        assertTrue(found.contains(sharedConfig));
        assertEquals("Expected no duplicate config entries", new HashSet<>(found).size(), found.size());
    }

    @Test
    public void testFindDepConfigFilePreferenceOrder() {
        VirtualFile bothRescript = myFixture.addFileToProject("deps/both/rescript.json", "{\"name\": \"both\"}").getVirtualFile();
        myFixture.addFileToProject("deps/both/bsconfig.json", "{\"name\": \"both\"}");
        assertEquals(bothRescript, ORJsLibraryManager.findDepConfigFile(bothRescript.getParent()));

        VirtualFile bsOnly = myFixture.addFileToProject("deps/bsonly/bsconfig.json", "{\"name\": \"bsonly\"}").getVirtualFile();
        assertEquals(bsOnly, ORJsLibraryManager.findDepConfigFile(bsOnly.getParent()));

        VirtualFile emptyDirMarker = myFixture.addFileToProject("deps/none/index.js", "").getVirtualFile();
        assertNull(ORJsLibraryManager.findDepConfigFile(emptyDirMarker.getParent()));
    }

    @Test
    public void testReadConfigDependenciesTransitiveMixedConfigsCycleGuardAndImplicitRuntime() throws IOException {
        Path tempDir = Files.createTempDirectory("or-js-lib-mgr-test").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        try {
            Path rootConfigPath = tempDir.resolve("rescript.json");
            Files.writeString(rootConfigPath, "{\"name\": \"root\", \"dependencies\": [\"dep-a\"]}", StandardCharsets.UTF_8);

            Path nodeModules = tempDir.resolve("node_modules");
            Path depA = nodeModules.resolve("dep-a");
            Path depB = nodeModules.resolve("dep-b");
            Path depC = nodeModules.resolve("dep-c");
            Path runtime = nodeModules.resolve("@rescript").resolve("runtime");

            Files.createDirectories(depA);
            Files.createDirectories(depB);
            Files.createDirectories(depC);
            Files.createDirectories(runtime);

            // dep-a (rescript.json) -> dep-b
            Files.writeString(depA.resolve("rescript.json"), "{\"name\": \"dep-a\", \"dependencies\": [\"dep-b\"]}", StandardCharsets.UTF_8);
            // dep-b (bsconfig.json) -> dep-a (cycle!) and dep-c
            Files.writeString(depB.resolve("bsconfig.json"), "{\"name\": \"dep-b\", \"bs-dependencies\": [\"dep-a\", \"dep-c\"]}", StandardCharsets.UTF_8);
            // dep-c has no config file

            VirtualFile tempRootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(tempRootVf);
            tempRootVf.refresh(false, true);

            VirtualFile rootConfigVf = tempRootVf.findChild("rescript.json");
            assertNotNull(rootConfigVf);

            String nodeModulesUrl = "file://" + tempRootVf.getPath() + "/node_modules/";
            ORJsLibraryManager manager = new ORJsLibraryManager();
            List<VirtualFile> deps = manager.readConfigDependencies(getProject(), nodeModulesUrl, rootConfigVf, new HashSet<>());

            Set<String> depPaths = new HashSet<>();
            for (VirtualFile dep : deps) {
                depPaths.add(dep.getPath());
            }

            assertTrue("Expected dep-a", depPaths.contains(depA.toRealPath().toString()));
            assertTrue("Expected dep-b", depPaths.contains(depB.toRealPath().toString()));
            assertTrue("Expected dep-c", depPaths.contains(depC.toRealPath().toString()));
            assertTrue("Expected implicit @rescript/runtime", depPaths.contains(runtime.toRealPath().toString()));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }

    @Test
    public void testReadConfigDependenciesHoistedSymlinkedWorkspaceAndPinnedDependencies() throws IOException {
        Path tempDir = Files.createTempDirectory("or-js-lib-hoisted-test").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        try {
            Path rootNodeModules = tempDir.resolve("node_modules");
            Path sharedPkg = tempDir.resolve("packages").resolve("shared");
            Path pinnedPkg = tempDir.resolve("packages").resolve("pinned");
            Path appPkg = tempDir.resolve("packages").resolve("app");
            Path runtime = rootNodeModules.resolve("@rescript").resolve("runtime");
            Path hoistedLib = rootNodeModules.resolve("hoisted-lib");

            Files.createDirectories(sharedPkg);
            Files.createDirectories(pinnedPkg);
            Files.createDirectories(appPkg);
            Files.createDirectories(runtime);
            Files.createDirectories(hoistedLib);
            Files.createDirectories(rootNodeModules.resolve("@acme"));

            Files.writeString(sharedPkg.resolve("rescript.json"),
                    "{\"name\": \"@acme/shared\", \"namespace\": true, \"dependencies\": [\"hoisted-lib\"]}",
                    StandardCharsets.UTF_8);
            Files.writeString(pinnedPkg.resolve("rescript.json"),
                    "{\"name\": \"@acme/pinned\"}",
                    StandardCharsets.UTF_8);
            Files.writeString(appPkg.resolve("rescript.json"),
                    "{\"name\": \"@acme/app\", \"dependencies\": [\"@acme/shared\"], \"pinned-dependencies\": [\"@acme/pinned\"]}",
                    StandardCharsets.UTF_8);

            Path sharedLink = rootNodeModules.resolve("@acme").resolve("shared");
            Path pinnedLink = rootNodeModules.resolve("@acme").resolve("pinned");
            Files.createSymbolicLink(sharedLink, Paths.get("../../packages/shared"));
            Files.createSymbolicLink(pinnedLink, Paths.get("../../packages/pinned"));

            VirtualFile tempRootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(tempRootVf);
            tempRootVf.refresh(false, true);

            VirtualFile appConfigVf = tempRootVf.findFileByRelativePath("packages/app/rescript.json");
            assertNotNull(appConfigVf);

            String localNodeModulesUrl = "file://" + appConfigVf.getParent().getPath() + "/node_modules/";
            ORJsLibraryManager manager = new ORJsLibraryManager();
            List<VirtualFile> deps = manager.readConfigDependencies(getProject(), localNodeModulesUrl, appConfigVf, new HashSet<>());

            Set<String> depPaths = new HashSet<>();
            for (VirtualFile dep : deps) {
                depPaths.add(dep.getPath());
            }

            assertTrue("Expected symlinked @acme/shared", depPaths.contains(sharedLink.toString()));
            assertTrue("Expected pinned @acme/pinned", depPaths.contains(pinnedLink.toString()));
            assertTrue("Expected transitive hoisted-lib", depPaths.contains(hoistedLib.toRealPath().toString()));
            assertTrue("Expected hoisted @rescript/runtime", depPaths.contains(runtime.toRealPath().toString()));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }

    @Test
    public void testReadConfigDependenciesSymlinkedCycleGuard() throws IOException {
        Path tempDir = Files.createTempDirectory("or-js-lib-cycle-test").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        try {
            Path rootNodeModules = tempDir.resolve("node_modules");
            Path pkgA = tempDir.resolve("packages").resolve("pkg-a");
            Path pkgB = tempDir.resolve("packages").resolve("pkg-b");

            Files.createDirectories(pkgA);
            Files.createDirectories(pkgB);
            Files.createDirectories(rootNodeModules.resolve("@acme"));

            Files.writeString(pkgA.resolve("rescript.json"),
                    "{\"name\": \"@acme/a\", \"dependencies\": [\"@acme/b\"]}",
                    StandardCharsets.UTF_8);
            Files.writeString(pkgB.resolve("rescript.json"),
                    "{\"name\": \"@acme/b\", \"pinned-dependencies\": [\"@acme/a\"]}",
                    StandardCharsets.UTF_8);

            Path linkA = rootNodeModules.resolve("@acme").resolve("a");
            Path linkB = rootNodeModules.resolve("@acme").resolve("b");
            Files.createSymbolicLink(linkA, Paths.get("../../packages/pkg-a"));
            Files.createSymbolicLink(linkB, Paths.get("../../packages/pkg-b"));

            VirtualFile tempRootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(tempRootVf);
            tempRootVf.refresh(false, true);

            VirtualFile configA = tempRootVf.findFileByRelativePath("packages/pkg-a/rescript.json");
            assertNotNull(configA);

            String localNodeModulesUrl = "file://" + configA.getParent().getPath() + "/node_modules/";
            ORJsLibraryManager manager = new ORJsLibraryManager();
            List<VirtualFile> deps = manager.readConfigDependencies(getProject(), localNodeModulesUrl, configA, new HashSet<>());

            Set<String> depPaths = new HashSet<>();
            for (VirtualFile dep : deps) {
                depPaths.add(dep.getPath());
            }

            assertTrue("Expected @acme/b", depPaths.contains(linkB.toString()));
            assertTrue("Expected @acme/a", depPaths.contains(linkA.toString()));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }

    @Test
    public void testReadConfigDependenciesMonorepoPerformance() throws IOException {
        Path tempDir = Files.createTempDirectory("or-js-lib-perf-test").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        try {
            Path rootNodeModules = tempDir.resolve("node_modules");
            Files.createDirectories(rootNodeModules.resolve("@rescript").resolve("runtime"));
            Files.createDirectories(rootNodeModules.resolve("@acme"));

            for (int i = 0; i < 50; i++) {
                Files.createDirectories(rootNodeModules.resolve("hoisted-dep-" + i));
            }

            for (int i = 0; i < 5; i++) {
                Path pkgDir = tempDir.resolve("packages").resolve("pkg-" + i);
                Files.createDirectories(pkgDir);
                String depEntry = i > 0 ? "\"@acme/pkg-" + (i - 1) + "\", " : "";
                String json = "{\"name\": \"@acme/pkg-" + i + "\", \"dependencies\": [" + depEntry
                        + "\"hoisted-dep-" + (i * 2) + "\", \"hoisted-dep-" + (i * 2 + 1) + "\"], "
                        + "\"pinned-dependencies\": [\"hoisted-dep-" + (i + 20) + "\"]}";
                Files.writeString(pkgDir.resolve("rescript.json"), json, StandardCharsets.UTF_8);
                Files.createSymbolicLink(rootNodeModules.resolve("@acme").resolve("pkg-" + i),
                        Paths.get("../../packages/pkg-" + i));
            }

            VirtualFile tempRootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(tempRootVf);
            tempRootVf.refresh(false, true);

            List<VirtualFile> configVfs = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                VirtualFile vf = tempRootVf.findFileByRelativePath("packages/pkg-" + i + "/rescript.json");
                assertNotNull(vf);
                configVfs.add(vf);
            }

            ORJsLibraryManager manager = new ORJsLibraryManager();
            Set<VirtualFile> warmupVisited = new HashSet<>();
            for (VirtualFile cfg : configVfs) {
                manager.readConfigDependencies(getProject(), "file://" + cfg.getParent().getPath() + "/node_modules/", cfg, warmupVisited);
            }

            long startNs = System.nanoTime();
            Set<VirtualFile> visited = new HashSet<>();
            Set<VirtualFile> resolved = new LinkedHashSet<>();
            for (VirtualFile cfg : configVfs) {
                resolved.addAll(manager.readConfigDependencies(getProject(), "file://" + cfg.getParent().getPath() + "/node_modules/", cfg, visited));
            }
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            System.out.println("ORJsLibraryManager monorepo perf (5 pkgs, 50 hoisted dirs): " + elapsedMs + " ms (resolved " + resolved.size() + " dirs)");

            assertTrue("Expected resolved dependencies across monorepo", resolved.size() >= 15);
            assertTrue("Expected readConfigDependencies wall time < 50 ms, actual: " + elapsedMs + " ms", elapsedMs < 50);
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }
}
