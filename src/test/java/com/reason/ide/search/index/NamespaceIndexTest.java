package com.reason.ide.search.index;

import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.intellij.util.indexing.*;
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
public class NamespaceIndexTest extends ORBasePlatformTestCase {

    @Test
    public void testInputFilterAcceptsRescriptBsAndDuneConfigs() {
        NamespaceIndex index = new NamespaceIndex();
        FileBasedIndex.InputFilter filter = index.getInputFilter();

        VirtualFile rescriptJson = myFixture.addFileToProject("rescript.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile bsConfigJson = myFixture.addFileToProject("bsconfig.json", "{\"name\": \"bs\"}").getVirtualFile();
        VirtualFile duneFile = myFixture.addFileToProject("dune", "(library (name mylib))").getVirtualFile();
        VirtualFile packageJson = myFixture.addFileToProject("package.json", "{\"name\": \"pkg\"}").getVirtualFile();

        assertTrue(filter.acceptInput(rescriptJson));
        assertTrue(filter.acceptInput(bsConfigJson));
        assertTrue(filter.acceptInput(duneFile));
        assertFalse(filter.acceptInput(packageJson));
    }

    @Test
    public void testIndexesRescriptJsonNamespaceInRescriptProject() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull(platformPkg);

        myFixture.addFileToProject("node_modules/" + platformPkg + "/bin/rescript.exe", "");
        VirtualFile sharedConfig = myFixture.addFileToProject(
                "packages/shared/rescript.json",
                "{\"name\": \"@acme/shared\", \"namespace\": true}").getVirtualFile();

        NamespaceIndex index = new NamespaceIndex();
        FileContent content = FileContentImpl.createByFile(sharedConfig, getProject());
        Map<String, Void> indexed = index.getIndexer().map(content);

        assertTrue("Expected AcmeShared namespace to be indexed", indexed.containsKey("AcmeShared"));
        assertEquals(1, indexed.size());

        Collection<String> liveKeys = FileBasedIndex.getInstance().getAllKeys(index.getName(), getProject());
        assertTrue("Expected FileBasedIndex to contain AcmeShared, actual: " + liveKeys, liveKeys.contains("AcmeShared"));
    }

    @Test
    public void testIndexesRescriptJsonNamespaceFromSymlinkedWorkspaceOnDisk() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull(platformPkg);

        myFixture.addFileToProject("rescript.json", "{\"name\": \"root\"}").getVirtualFile();
        myFixture.addFileToProject("node_modules/" + platformPkg + "/bin/rescript.exe", "");

        Path tempDir = Files.createTempDirectory("namespace-index-symlink-test").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        try {
            Path sharedPkg = tempDir.resolve("packages").resolve("shared");
            Files.createDirectories(sharedPkg);
            Files.writeString(sharedPkg.resolve("rescript.json"),
                    "{\"name\": \"@acme/shared\", \"namespace\": true}",
                    StandardCharsets.UTF_8);

            Path acmeDir = tempDir.resolve("node_modules").resolve("@acme");
            Files.createDirectories(acmeDir);
            Path sharedLink = acmeDir.resolve("shared");
            Files.createSymbolicLink(sharedLink, Paths.get("../../packages/shared"));

            VirtualFile tempRootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(tempRootVf);
            tempRootVf.refresh(false, true);

            VirtualFile linkedConfig = tempRootVf.findFileByRelativePath("node_modules/@acme/shared/rescript.json");
            assertNotNull(linkedConfig);

            NamespaceIndex index = new NamespaceIndex();
            FileContent content = FileContentImpl.createByFile(linkedConfig, getProject());
            Map<String, Void> indexed = index.getIndexer().map(content);

            assertTrue("Expected AcmeShared namespace for symlinked workspace", indexed.containsKey("AcmeShared"));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }

    @Test
    public void testIndexesBsConfigNamespaceInBuckleScriptProject() throws IOException {
        String hostOs = ORPlatform.getOsPrefix();
        assertNotNull(hostOs);

        myFixture.addFileToProject("node_modules/bs-platform/" + hostOs + "/bsc.exe", "");
        VirtualFile bsConfig = myFixture.addFileToProject(
                "bsconfig.json",
                "{\"name\": \"@legacy/pkg\", \"namespace\": true}").getVirtualFile();

        NamespaceIndex index = new NamespaceIndex();
        FileContent content = FileContentImpl.createByFile(bsConfig, getProject());
        Map<String, Void> indexed = index.getIndexer().map(content);

        assertTrue("Expected LegacyPkg namespace to be indexed", indexed.containsKey("LegacyPkg"));
        assertEquals(1, indexed.size());
    }

    @Test
    public void testIndexesDuneLibraryNamespace() throws IOException {
        VirtualFile duneFile = myFixture.addFileToProject("mylib/dune", "(library (name mylib))").getVirtualFile();

        NamespaceIndex index = new NamespaceIndex();
        FileContent content = FileContentImpl.createByFile(duneFile, getProject());
        Map<String, Void> indexed = index.getIndexer().map(content);

        assertTrue("Expected Mylib namespace to be indexed", indexed.containsKey("Mylib"));
        assertEquals(1, indexed.size());
    }

    @Test
    public void testDoesNotIndexWhenNoNamespaceOrNoCompilerInstallation() throws IOException {
        VirtualFile noInstallConfig = myFixture.addFileToProject(
                "orphan/rescript.json",
                "{\"name\": \"@acme/orphan\", \"namespace\": true}").getVirtualFile();

        NamespaceIndex index = new NamespaceIndex();
        FileContent noInstallContent = FileContentImpl.createByFile(noInstallConfig, getProject());
        assertTrue(index.getIndexer().map(noInstallContent).isEmpty());

        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull(platformPkg);
        myFixture.addFileToProject("node_modules/" + platformPkg + "/bin/rescript.exe", "");

        VirtualFile noNamespaceConfig = myFixture.addFileToProject(
                "plain/rescript.json",
                "{\"name\": \"plain\", \"namespace\": false}").getVirtualFile();
        FileContent noNamespaceContent = FileContentImpl.createByFile(noNamespaceConfig, getProject());
        assertTrue(index.getIndexer().map(noNamespaceContent).isEmpty());
    }
}
