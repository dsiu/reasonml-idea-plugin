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
}
