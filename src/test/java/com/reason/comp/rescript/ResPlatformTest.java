package com.reason.comp.rescript;

import com.intellij.openapi.editor.ex.*;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.intellij.psi.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.ide.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;

import static com.reason.comp.ORConstants.*;

@RunWith(JUnit4.class)
public class ResPlatformTest extends ORBasePlatformTestCase {

    @Test
    public void testAllOfficialRescriptPlatformPackages() {
        assertEquals("@rescript/darwin-arm64", ORPlatform.getRescriptPlatformPackage("darwin", "arm64"));
        assertEquals("@rescript/darwin-x64", ORPlatform.getRescriptPlatformPackage("darwin", "x64"));
        assertEquals("@rescript/linux-arm64", ORPlatform.getRescriptPlatformPackage("linux", "arm64"));
        assertEquals("@rescript/linux-x64", ORPlatform.getRescriptPlatformPackage("linux", "x64"));
        assertEquals("@rescript/win32-x64", ORPlatform.getRescriptPlatformPackage("win32", "x64"));

        assertNull(ORPlatform.getRescriptPlatformPackage("win32", "arm64"));
        assertNull(ORPlatform.getRescriptPlatformPackage("freebsd", "x64"));
        assertNull(ORPlatform.getRescriptPlatformPackage(null, "arm64"));
        assertNull(ORPlatform.getRescriptPlatformPackage("darwin", null));
    }

    @Test
    public void testDarwinArm64NativeRescriptPreferredOverDotBinAndLegacy() {
        VirtualFile config = myFixture.addFileToProject("v12darwin/rescript.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile nativeRescript = myFixture.addFileToProject("v12darwin/node_modules/@rescript/darwin-arm64/bin/rescript.exe", "").getVirtualFile();
        VirtualFile nativeBsc = myFixture.addFileToProject("v12darwin/node_modules/@rescript/darwin-arm64/bin/bsc.exe", "").getVirtualFile();
        myFixture.addFileToProject("v12darwin/node_modules/.bin/rescript", "");
        myFixture.addFileToProject("v12darwin/node_modules/.bin/bsc", "");
        myFixture.addFileToProject("v12darwin/node_modules/rescript/darwin/rescript", "");
        myFixture.addFileToProject("v12darwin/node_modules/rescript/darwin/bsc", "");

        VirtualFile foundRescript = ResPlatform.findExecutableForConfig(getProject(), config, RESCRIPT_EXE_NAME, "darwin", "arm64");
        VirtualFile foundBsc = ResPlatform.findExecutableForConfig(getProject(), config, BSC_EXE_NAME, "darwin", "arm64");

        assertEquals(nativeRescript, foundRescript);
        assertEquals(nativeBsc, foundBsc);
    }

    @Test
    public void testLinuxX64NativeBscAndRescriptWithExeSuffix() {
        VirtualFile config = myFixture.addFileToProject("v12linux/rescript.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile nativeRescript = myFixture.addFileToProject("v12linux/node_modules/@rescript/linux-x64/bin/rescript.exe", "").getVirtualFile();
        VirtualFile nativeBsc = myFixture.addFileToProject("v12linux/node_modules/@rescript/linux-x64/bin/bsc.exe", "").getVirtualFile();

        assertEquals(nativeRescript, ResPlatform.findExecutableForConfig(getProject(), config, RESCRIPT_EXE_NAME, "linux", "x64"));
        assertEquals(nativeBsc, ResPlatform.findExecutableForConfig(getProject(), config, BSC_EXE_NAME, "linux", "x64"));
    }

    @Test
    public void testWin32X64NativeAndDotBinCmdFallback() {
        VirtualFile config = myFixture.addFileToProject("v12win/rescript.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile nativeRescript = myFixture.addFileToProject("v12win/node_modules/@rescript/win32-x64/bin/rescript.exe", "").getVirtualFile();
        assertEquals(nativeRescript, ResPlatform.findExecutableForConfig(getProject(), config, RESCRIPT_EXE_NAME, "win32", "x64"));

        VirtualFile configFallback = myFixture.addFileToProject("v12wincmd/rescript.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile cmdWrapper = myFixture.addFileToProject("v12wincmd/node_modules/.bin/rescript.cmd", "").getVirtualFile();
        assertEquals(cmdWrapper, ResPlatform.findExecutableForConfig(getProject(), configFallback, RESCRIPT_EXE_NAME, "win32", "x64"));
    }

    @Test
    public void testDotBinRescriptFallback() {
        VirtualFile config = myFixture.addFileToProject("dotbin/rescript.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile dotBinRescript = myFixture.addFileToProject("dotbin/node_modules/.bin/rescript", "").getVirtualFile();
        VirtualFile dotBinBsc = myFixture.addFileToProject("dotbin/node_modules/.bin/bsc", "").getVirtualFile();

        assertEquals(dotBinRescript, ResPlatform.findExecutableForConfig(getProject(), config, RESCRIPT_EXE_NAME, "darwin", "arm64"));
        assertEquals(dotBinBsc, ResPlatform.findExecutableForConfig(getProject(), config, BSC_EXE_NAME, "darwin", "arm64"));
    }

    @Test
    public void testLegacyRescriptDarwinBscAndRescriptFallback() {
        VirtualFile config = myFixture.addFileToProject("legacy/bsconfig.json", "{\"name\": \"app\"}").getVirtualFile();
        VirtualFile legacyBsc = myFixture.addFileToProject("legacy/node_modules/rescript/darwin/bsc", "").getVirtualFile();
        VirtualFile legacyRescript = myFixture.addFileToProject("legacy/node_modules/rescript/darwin/rescript", "").getVirtualFile();

        assertEquals(legacyBsc, ResPlatform.findExecutableForConfig(getProject(), config, BSC_EXE_NAME, "darwin", "arm64"));
        assertEquals(legacyRescript, ResPlatform.findExecutableForConfig(getProject(), config, RESCRIPT_EXE_NAME, "darwin", "arm64"));
    }

    @Test
    public void testBuckleScriptBsPlatformNotClaimedByResPlatform() {
        String hostOs = ORPlatform.getOsPrefix();
        assertNotNull("Host OS prefix should be detected", hostOs);

        VirtualFile bsConfig = myFixture.addFileToProject("bsproj/bsconfig.json", "{\"name\": \"bs-app\"}").getVirtualFile();
        VirtualFile bsBsc = myFixture.addFileToProject("bsproj/node_modules/bs-platform/" + hostOs + "/bsc.exe", "").getVirtualFile();
        myFixture.addFileToProject("bsproj/node_modules/.bin/bsc", "");
        PsiFile sourceFile = myFixture.addFileToProject("bsproj/src/App.re", "let x = 1;");

        assertNull(ResPlatform.findRescriptExecutable(getProject(), sourceFile.getVirtualFile()));
        assertNull(ResPlatform.findBscExecutable(getProject(), sourceFile.getVirtualFile()));
        assertEquals(bsBsc, BsPlatform.findBscExecutable(getProject(), sourceFile.getVirtualFile()));
        assertFalse(ResPlatform.findConfigFiles(getProject()).contains(bsConfig));

        ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
        ORResolvedCompiler<? extends ORCompiler> resolved = compilerManager.getCompiler(sourceFile.getVirtualFile());
        assertNotNull(resolved);
        assertEquals(ORCompiler.CompilerType.BS, resolved.getType());
        assertEquals(bsBsc.getPath(), resolved.getPath());
    }

    @Test
    public void testV12ProjectDetectionAndCompilerManagerResolution() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        VirtualFile config = myFixture.addFileToProject("v12proj/rescript.json", "{\"name\": \"v12-app\"}").getVirtualFile();
        VirtualFile nativeRescript = myFixture.addFileToProject("v12proj/node_modules/" + platformPkg + "/bin/rescript.exe", "").getVirtualFile();
        VirtualFile nativeBsc = myFixture.addFileToProject("v12proj/node_modules/" + platformPkg + "/bin/bsc.exe", "").getVirtualFile();
        PsiFile sourceFile = myFixture.addFileToProject("v12proj/src/Main.res", "let x = 1");

        List<VirtualFile> configs = ResPlatform.findConfigFiles(getProject());
        assertTrue("Expected v12 rescript.json in ResPlatform.findConfigFiles()", configs.contains(config));

        ResCompiler resCompiler = getProject().getService(ResCompiler.class);
        assertTrue(resCompiler.isAvailable(getProject()));

        assertEquals(nativeRescript, ResPlatform.findRescriptExecutable(getProject(), sourceFile.getVirtualFile()));
        assertEquals(nativeBsc, ResPlatform.findBscExecutable(getProject(), sourceFile.getVirtualFile()));

        ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
        ORResolvedCompiler<? extends ORCompiler> resolved = compilerManager.getCompiler(sourceFile.getVirtualFile());
        assertNotNull(resolved);
        assertEquals(ORCompiler.CompilerType.RESCRIPT, resolved.getType());
        assertEquals(nativeBsc.getPath(), resolved.getPath());
    }

    @Test
    public void testVersionDetectionUsesUppercaseVAndFallsBackToBsc() throws IOException {
        Path tempDir = Files.createTempDirectory("rescript-version-test");
        try {
            // Stub rescript that only succeeds on -V (fails on -v)
            Path rescriptStub = tempDir.resolve("rescript.sh");
            Files.writeString(rescriptStub,
                    "#!/bin/sh\n" +
                            "if [ \"$1\" = \"-V\" ]; then echo 'rescript 12.3.1'; exit 0; fi\n" +
                            "echo 'unexpected flag' >&2; exit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(rescriptStub.toFile().setExecutable(true));

            assertEquals("rescript 12.3.1", ResCompiler.readVersionOutput(rescriptStub.toString(), "-V"));
            assertNull(ResCompiler.readVersionOutput(rescriptStub.toString(), "-v"));

            // Stub bsc that succeeds on -v and -version
            Path bscStub = tempDir.resolve("bsc.sh");
            Files.writeString(bscStub,
                    "#!/bin/sh\n" +
                            "if [ \"$1\" = \"-v\" ] || [ \"$1\" = \"-version\" ]; then echo 'ReScript 11.1.4'; exit 0; fi\n" +
                            "exit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(bscStub.toFile().setExecutable(true));

            assertEquals("ReScript 11.1.4", ResCompiler.readVersionOutput(bscStub.toString(), "-v"));
            assertEquals("ReScript 11.1.4", ResCompiler.readVersionOutput(bscStub.toString(), "-version"));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testFormatWithRescriptStdinSuccessAndErrorPreservesCode() throws IOException {
        Path tempDir = Files.createTempDirectory("rescript-format-test");
        try {
            Path rescriptStub = tempDir.resolve("rescript-fmt.sh");
            Files.writeString(rescriptStub,
                    "#!/bin/sh\n" +
                            "if [ \"$1\" = \"format\" ] && [ \"$2\" = \"--stdin\" ]; then\n" +
                            "  INPUT=$(cat)\n" +
                            "  if [ \"$INPUT\" = \"let x=1\" ]; then\n" +
                            "    printf 'let x = 1\\n'\n" +
                            "    exit 0\n" +
                            "  fi\n" +
                            "  if [ \"$3\" = \".resi\" ] && [ \"$INPUT\" = \"let x:int\" ]; then\n" +
                            "    printf 'let x: int\\n'\n" +
                            "    exit 0\n" +
                            "  fi\n" +
                            "  echo 'Syntax error!' >&2\n" +
                            "  exit 1\n" +
                            "fi\n" +
                            "exit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(rescriptStub.toFile().setExecutable(true));

            assertEquals("let x = 1\n", ResFormatProcess.formatWithRescriptStdin(rescriptStub.toString(), false, "let x=1"));
            assertEquals("let x: int\n", ResFormatProcess.formatWithRescriptStdin(rescriptStub.toString(), true, "let x:int"));
            assertEquals("let x = (", ResFormatProcess.formatWithRescriptStdin(rescriptStub.toString(), false, "let x = ("));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testFindRescriptExecutableLatencyInNestedNodeModules() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);

        VirtualFile nativeRescript = myFixture.addFileToProject("monorepo/node_modules/" + platformPkg + "/bin/rescript.exe", "").getVirtualFile();
        for (int i = 0; i < 40; i++) {
            myFixture.addFileToProject("monorepo/node_modules/pkg-" + i + "/index.js", "");
        }
        myFixture.addFileToProject("monorepo/packages/app/node_modules/local-only/index.js", "");
        myFixture.addFileToProject("monorepo/packages/app/rescript.json", "{\"name\": \"nested-app\"}");
        VirtualFile deepSource = myFixture.addFileToProject("monorepo/packages/app/src/features/auth/Login.res", "let x = 1").getVirtualFile();

        // Warmup
        for (int i = 0; i < 50; i++) {
            assertEquals(nativeRescript, ResPlatform.findRescriptExecutable(getProject(), deepSource));
        }

        int iterations = 200;
        long startNs = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            VirtualFile found = ResPlatform.findRescriptExecutable(getProject(), deepSource);
            assertEquals(nativeRescript, found);
        }
        long elapsedNs = System.nanoTime() - startNs;
        double avgMs = (elapsedNs / (double) iterations) / 1_000_000.0;
        System.out.printf("ResPlatform.findRescriptExecutable() avg latency over %d runs: %.4f ms%n", iterations, avgMs);
        assertTrue("Expected latency < 20 ms, got " + avgMs + " ms", avgMs < 20.0);
    }

    @Test
    public void testRealRescriptV12BinaryWhenConfigured() throws IOException {
        String binDir = System.getenv("RESCRIPT_V12_BIN");
        if (binDir == null || binDir.isEmpty()) {
            return;
        }
        Path rescriptExe = Path.of(binDir, "rescript.exe");
        Path bscExe = Path.of(binDir, "bsc.exe");
        if (!Files.isExecutable(rescriptExe) || !Files.isExecutable(bscExe)) {
            return;
        }

        String rescriptVersion = ResCompiler.readVersionOutput(rescriptExe.toString(), "-V");
        assertNotNull(rescriptVersion);
        assertTrue("Unexpected rescript -V output: " + rescriptVersion, rescriptVersion.startsWith("rescript 12."));

        String bscVersion = ResCompiler.readVersionOutput(bscExe.toString(), "-v");
        assertNotNull(bscVersion);
        assertTrue("Unexpected bsc -v output: " + bscVersion, bscVersion.startsWith("ReScript 12."));

        assertEquals("let x = 1\n", ResFormatProcess.formatWithRescriptStdin(rescriptExe.toString(), false, "let x=1"));
        assertEquals("let x: int\n", ResFormatProcess.formatWithRescriptStdin(rescriptExe.toString(), true, "let x:int"));
        assertEquals("let x = (\n", ResFormatProcess.formatWithRescriptStdin(rescriptExe.toString(), false, "let x = (\n"));
    }

    @Test
    public void testCompilerManagerFallsBackToRescriptWhenBscAbsent() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);
        ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);

        // 1. rescript.json with only rescript binary (no bsc)
        VirtualFile rescriptOnlyBin1 = myFixture.addFileToProject("resOnlyJson/node_modules/" + platformPkg + "/bin/rescript.exe", "").getVirtualFile();
        myFixture.addFileToProject("resOnlyJson/rescript.json", "{\"name\": \"res-only\"}");
        VirtualFile resSource1 = myFixture.addFileToProject("resOnlyJson/src/App.res", "let x = 1").getVirtualFile();

        ORResolvedCompiler<? extends ORCompiler> resolved1 = compilerManager.getCompiler(resSource1);
        assertNotNull(resolved1);
        assertEquals(ORCompiler.CompilerType.RESCRIPT, resolved1.getType());
        assertEquals(rescriptOnlyBin1.getPath(), resolved1.getPath());

        // 2. bsconfig.json with only rescript binary (no bsc)
        VirtualFile rescriptOnlyBin2 = myFixture.addFileToProject("resOnlyBs/node_modules/" + platformPkg + "/bin/rescript.exe", "").getVirtualFile();
        myFixture.addFileToProject("resOnlyBs/bsconfig.json", "{\"name\": \"res-only-bs\"}");
        VirtualFile resSource2 = myFixture.addFileToProject("resOnlyBs/src/App.res", "let x = 1").getVirtualFile();

        ORResolvedCompiler<? extends ORCompiler> resolved2 = compilerManager.getCompiler(resSource2);
        assertNotNull(resolved2);
        assertEquals(ORCompiler.CompilerType.RESCRIPT, resolved2.getType());
        assertEquals(rescriptOnlyBin2.getPath(), resolved2.getPath());
    }

    @Test
    public void testORPlatformFindBinaryFallbackChainAndNullOs() {
        VirtualFile dir1 = myFixture.addFileToProject("bin1/darwinarm64/bsc.exe", "").getVirtualFile().getParent().getParent();
        myFixture.addFileToProject("bin1/darwin/bsc.exe", "");
        assertNull(ORPlatform.findBinary(dir1, BSC_EXE_NAME, null, "arm64"));
        assertEquals(dir1.findFileByRelativePath("darwinarm64/bsc.exe"), ORPlatform.findBinary(dir1, BSC_EXE_NAME, "darwin", "arm64"));
        assertEquals(dir1.findFileByRelativePath("darwin/bsc.exe"), ORPlatform.findBinary(dir1, BSC_EXE_NAME, "darwin", "x64"));

        // os/bsc.exe preferred over os/bsc
        VirtualFile dir2 = myFixture.addFileToProject("bin2/linux/bsc.exe", "").getVirtualFile().getParent().getParent();
        myFixture.addFileToProject("bin2/linux/bsc", "");
        assertEquals(dir2.findFileByRelativePath("linux/bsc.exe"), ORPlatform.findBinary(dir2, BSC_EXE_NAME, "linux", "x64"));

        // os/bsc preferred over wrapper
        VirtualFile dir3 = myFixture.addFileToProject("bin3/linux/bsc", "").getVirtualFile().getParent().getParent();
        myFixture.addFileToProject("bin3/bsc", "");
        assertEquals(dir3.findFileByRelativePath("linux/bsc"), ORPlatform.findBinary(dir3, BSC_EXE_NAME, "linux", "x64"));

        // wrapper: bsc.cmd on win32, bsc on darwin
        VirtualFile dir4 = myFixture.addFileToProject("bin4/bsc.cmd", "").getVirtualFile().getParent();
        myFixture.addFileToProject("bin4/bsc", "");
        myFixture.addFileToProject("bin4/bin/bsc.exe", "");
        assertEquals(dir4.findFileByRelativePath("bsc.cmd"), ORPlatform.findBinary(dir4, BSC_EXE_NAME, "win32", "x64"));
        assertEquals(dir4.findFileByRelativePath("bsc"), ORPlatform.findBinary(dir4, BSC_EXE_NAME, "darwin", "x64"));

        // bin/bsc.exe preferred over lib/bsc.exe
        VirtualFile dir5 = myFixture.addFileToProject("bin5/bin/bsc.exe", "").getVirtualFile().getParent().getParent();
        myFixture.addFileToProject("bin5/lib/bsc.exe", "");
        assertEquals(dir5.findFileByRelativePath("bin/bsc.exe"), ORPlatform.findBinary(dir5, BSC_EXE_NAME, "darwin", "x64"));

        // lib/bsc.exe last resort
        VirtualFile dir6 = myFixture.addFileToProject("bin6/lib/bsc.exe", "").getVirtualFile().getParent().getParent();
        assertEquals(dir6.findFileByRelativePath("lib/bsc.exe"), ORPlatform.findBinary(dir6, BSC_EXE_NAME, "darwin", "x64"));
    }

    @Test
    public void testORPlatformWrapperExtensionFindNodeModulesAndGetArch() {
        assertEquals(".cmd", ORPlatform.getOsBinaryWrapperExtension("win32"));
        assertEquals("", ORPlatform.getOsBinaryWrapperExtension("darwin"));
        assertEquals("", ORPlatform.getOsBinaryWrapperExtension(null));

        assertNull(ORPlatform.findNodeModules(getProject(), null));

        VirtualFile localConfig = myFixture.addFileToProject("nmLocal/rescript.json", "{}").getVirtualFile();
        VirtualFile localNm = myFixture.addFileToProject("nmLocal/node_modules/pkg/index.js", "").getVirtualFile().getParent().getParent();
        assertEquals(localNm, ORPlatform.findNodeModules(getProject(), localConfig));

        VirtualFile ancestorNm = myFixture.addFileToProject("nmMono/node_modules/pkg/index.js", "").getVirtualFile().getParent().getParent();
        VirtualFile nestedConfig = myFixture.addFileToProject("nmMono/packages/sub/rescript.json", "{}").getVirtualFile();
        assertEquals(ancestorNm, ORPlatform.findNodeModules(getProject(), nestedConfig));

        String originalArch = System.getProperty("os.arch");
        try {
            System.setProperty("os.arch", "aarch64");
            assertEquals("arm64", ORPlatform.getArch());
            System.setProperty("os.arch", "arm64");
            assertEquals("arm64", ORPlatform.getArch());
            System.setProperty("os.arch", "x86_64");
            assertEquals("x64", ORPlatform.getArch());
            System.setProperty("os.arch", "amd64");
            assertEquals("x64", ORPlatform.getArch());
            System.setProperty("os.arch", "x64");
            assertEquals("x64", ORPlatform.getArch());
            System.setProperty("os.arch", "riscv64");
            assertNull(ORPlatform.getArch());
        } finally {
            if (originalArch != null) {
                System.setProperty("os.arch", originalArch);
            } else {
                System.clearProperty("os.arch");
            }
        }
    }

    @Test
    public void testResPlatformEdgeCasesAndSymlinkRejection() throws IOException {
        assertNull(ResPlatform.findExecutableForConfig(getProject(), null, RESCRIPT_EXE_NAME, "darwin", "arm64"));

        // win32 .bin/rescript without .cmd fallback
        VirtualFile winNoCmdConfig = myFixture.addFileToProject("winNoCmd/rescript.json", "{}").getVirtualFile();
        VirtualFile winDotBin = myFixture.addFileToProject("winNoCmd/node_modules/.bin/rescript", "").getVirtualFile();
        assertEquals(winDotBin, ResPlatform.findExecutableForConfig(getProject(), winNoCmdConfig, RESCRIPT_EXE_NAME, "win32", "x64"));

        // bsconfig.json + .bin/bsc with node_modules/rescript
        VirtualFile bsWithRescriptDir = myFixture.addFileToProject("bsResDir/bsconfig.json", "{}").getVirtualFile();
        VirtualFile bsc1 = myFixture.addFileToProject("bsResDir/node_modules/.bin/bsc", "").getVirtualFile();
        myFixture.addFileToProject("bsResDir/node_modules/rescript/package.json", "{}");
        assertEquals(bsc1, ResPlatform.findExecutableForConfig(getProject(), bsWithRescriptDir, BSC_EXE_NAME, "darwin", "arm64"));

        // bsconfig.json + .bin/bsc with node_modules/@rescript
        VirtualFile bsWithScopeDir = myFixture.addFileToProject("bsScopeDir/bsconfig.json", "{}").getVirtualFile();
        VirtualFile bsc2 = myFixture.addFileToProject("bsScopeDir/node_modules/.bin/bsc", "").getVirtualFile();
        myFixture.addFileToProject("bsScopeDir/node_modules/@rescript/runtime/package.json", "{}");
        assertEquals(bsc2, ResPlatform.findExecutableForConfig(getProject(), bsWithScopeDir, BSC_EXE_NAME, "darwin", "arm64"));

        // bsconfig.json + .bin/bsc with node_modules/.bin/rescript
        VirtualFile bsWithDotBinRes = myFixture.addFileToProject("bsDotBinRes/bsconfig.json", "{}").getVirtualFile();
        VirtualFile bsc3 = myFixture.addFileToProject("bsDotBinRes/node_modules/.bin/bsc", "").getVirtualFile();
        myFixture.addFileToProject("bsDotBinRes/node_modules/.bin/rescript", "");
        assertEquals(bsc3, ResPlatform.findExecutableForConfig(getProject(), bsWithDotBinRes, BSC_EXE_NAME, "darwin", "arm64"));

        // Real symlink .bin/bsc -> ../bs-platform/darwin/bsc.exe must be rejected
        Path tempDir = Files.createTempDirectory("rescript-symlink-test").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());
        try {
            Path bsConfigPath = tempDir.resolve("bsconfig.json");
            Files.writeString(bsConfigPath, "{\"name\": \"bs\"}", StandardCharsets.UTF_8);
            Path bsBscTarget = tempDir.resolve("node_modules/bs-platform/darwin/bsc.exe");
            Files.createDirectories(bsBscTarget.getParent());
            Files.writeString(bsBscTarget, "", StandardCharsets.UTF_8);

            Path dotBinDir = tempDir.resolve("node_modules/.bin");
            Files.createDirectories(dotBinDir);
            Files.createSymbolicLink(dotBinDir.resolve("bsc"), Path.of("../bs-platform/darwin/bsc.exe"));

            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile nmVf = rootVf.findChild("node_modules");
            VirtualFile bsConfigVf = rootVf.findChild("bsconfig.json");
            assertNotNull(nmVf);
            assertNotNull(bsConfigVf);

            assertNull(ResPlatform.findRescriptBinaryInNodeModules(nmVf, bsConfigVf, BSC_EXE_NAME, "darwin", "arm64"));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testFindConfigFilesAndIsAvailableNoBinaryVsBscOnly() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);
        ResCompiler resCompiler = getProject().getService(ResCompiler.class);

        // No-binary project: not in findConfigFiles, isAvailable == false
        VirtualFile noBinConfig = myFixture.addFileToProject("noBin/rescript.json", "{\"name\": \"no-bin\"}").getVirtualFile();
        assertFalse(ResPlatform.findConfigFiles(getProject()).contains(noBinConfig));
        assertFalse(resCompiler.isAvailable(getProject()));

        // bsc-only project: present in findConfigFiles, isAvailable == true
        VirtualFile bscOnlyConfig = myFixture.addFileToProject("bscOnly/rescript.json", "{\"name\": \"bsc-only\"}").getVirtualFile();
        myFixture.addFileToProject("bscOnly/node_modules/" + platformPkg + "/bin/bsc.exe", "");
        assertTrue(ResPlatform.findConfigFiles(getProject()).contains(bscOnlyConfig));
        assertTrue(resCompiler.isAvailable(getProject()));
    }

    @Test
    public void testResCompilerGetFullVersionDirectWithStubs() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);
        ResCompiler resCompiler = getProject().getService(ResCompiler.class);

        Path tempDir = Files.createTempDirectory("rescript-full-version-test");
        try {
            // 1. Neither binary -> "unknown (rescript not found)"
            Path p1 = tempDir.resolve("none");
            Files.createDirectories(p1.resolve("src"));
            Files.writeString(p1.resolve("rescript.json"), "{\"name\":\"none\"}", StandardCharsets.UTF_8);
            Path src1 = Files.writeString(p1.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            VirtualFile vf1 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src1);
            assertNotNull(vf1);
            assertEquals("unknown (rescript not found)", resCompiler.getFullVersion(vf1));

            // 2. rescript -V success
            Path p2 = tempDir.resolve("rescriptOk");
            Path bin2 = p2.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(bin2);
            Files.createDirectories(p2.resolve("src"));
            Files.writeString(p2.resolve("rescript.json"), "{\"name\":\"ok\"}", StandardCharsets.UTF_8);
            Path src2 = Files.writeString(p2.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            Path res2 = bin2.resolve("rescript.exe");
            Files.writeString(res2, "#!/bin/sh\nif [ \"$1\" = \"-V\" ]; then echo 'rescript 12.3.1'; exit 0; fi\nexit 1\n", StandardCharsets.UTF_8);
            assertTrue(res2.toFile().setExecutable(true));
            VirtualFile root2 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p2);
            assertNotNull(root2);
            root2.refresh(false, true);
            assertEquals("rescript 12.3.1", resCompiler.getFullVersion(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src2)));

            // 3. rescript -V fails -> fallback to bsc -v
            Path p3 = tempDir.resolve("fallbackBscV");
            Path bin3 = p3.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(bin3);
            Files.createDirectories(p3.resolve("src"));
            Files.writeString(p3.resolve("rescript.json"), "{\"name\":\"fb1\"}", StandardCharsets.UTF_8);
            Path src3 = Files.writeString(p3.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            Path res3 = bin3.resolve("rescript.exe");
            Files.writeString(res3, "#!/bin/sh\nexit 1\n", StandardCharsets.UTF_8);
            assertTrue(res3.toFile().setExecutable(true));
            Path bsc3 = bin3.resolve("bsc.exe");
            Files.writeString(bsc3, "#!/bin/sh\nif [ \"$1\" = \"-v\" ]; then echo 'ReScript 11.1.0'; exit 0; fi\nexit 1\n", StandardCharsets.UTF_8);
            assertTrue(bsc3.toFile().setExecutable(true));
            VirtualFile root3 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p3);
            assertNotNull(root3);
            root3.refresh(false, true);
            assertEquals("ReScript 11.1.0", resCompiler.getFullVersion(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src3)));

            // 4. bsc -v fails -> fallback to bsc -version
            Path p4 = tempDir.resolve("fallbackBscVersion");
            Path bin4 = p4.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(bin4);
            Files.createDirectories(p4.resolve("src"));
            Files.writeString(p4.resolve("rescript.json"), "{\"name\":\"fb2\"}", StandardCharsets.UTF_8);
            Path src4 = Files.writeString(p4.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            Path bsc4 = bin4.resolve("bsc.exe");
            Files.writeString(bsc4, "#!/bin/sh\nif [ \"$1\" = \"-version\" ]; then echo 'ReScript 10.1.4'; exit 0; fi\nexit 1\n", StandardCharsets.UTF_8);
            assertTrue(bsc4.toFile().setExecutable(true));
            VirtualFile root4 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p4);
            assertNotNull(root4);
            root4.refresh(false, true);
            assertEquals("ReScript 10.1.4", resCompiler.getFullVersion(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src4)));

            // 5. blank output with exit 0 -> "unknown"
            Path p5 = tempDir.resolve("blankOut");
            Path bin5 = p5.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(bin5);
            Files.createDirectories(p5.resolve("src"));
            Files.writeString(p5.resolve("rescript.json"), "{\"name\":\"blank\"}", StandardCharsets.UTF_8);
            Path src5 = Files.writeString(p5.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            Path res5 = bin5.resolve("rescript.exe");
            Files.writeString(res5, "#!/bin/sh\necho '   '\nexit 0\n", StandardCharsets.UTF_8);
            assertTrue(res5.toFile().setExecutable(true));
            VirtualFile root5 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p5);
            assertNotNull(root5);
            root5.refresh(false, true);
            assertEquals("unknown", resCompiler.getFullVersion(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src5)));

            // 6. non-zero exit -> "unknown"
            Path p6 = tempDir.resolve("nonZero");
            Path bin6 = p6.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(bin6);
            Files.createDirectories(p6.resolve("src"));
            Files.writeString(p6.resolve("rescript.json"), "{\"name\":\"nz\"}", StandardCharsets.UTF_8);
            Path src6 = Files.writeString(p6.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            Path res6 = bin6.resolve("rescript.exe");
            Files.writeString(res6, "#!/bin/sh\nexit 2\n", StandardCharsets.UTF_8);
            assertTrue(res6.toFile().setExecutable(true));
            VirtualFile root6 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p6);
            assertNotNull(root6);
            root6.refresh(false, true);
            assertEquals("unknown", resCompiler.getFullVersion(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src6)));

            // 7. IOException (non-executable binary) -> "error: ..."
            Path p7 = tempDir.resolve("ioErr");
            Path bin7 = p7.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(bin7);
            Files.createDirectories(p7.resolve("src"));
            Files.writeString(p7.resolve("rescript.json"), "{\"name\":\"ioerr\"}", StandardCharsets.UTF_8);
            Path src7 = Files.writeString(p7.resolve("src/A.res"), "let x = 1", StandardCharsets.UTF_8);
            Path res7 = bin7.resolve("rescript.exe");
            Files.writeString(res7, "#!/bin/sh\necho 'nope'\n", StandardCharsets.UTF_8);
            assertTrue(res7.toFile().setExecutable(false));
            VirtualFile root7 = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(p7);
            assertNotNull(root7);
            root7.refresh(false, true);
            String errVersion = resCompiler.getFullVersion(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(src7));
            assertTrue("Expected 'error: ...', got: " + errVersion, errVersion.startsWith("error: "));
        } finally {
            deleteRecursively(tempDir);
        }
    }

    @Test
    public void testResFormatProcessFormatAndStdinEdgeCases() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);
        ResFormatProcess formatProcess = getProject().getService(ResFormatProcess.class);

        // Empty code returns immediately
        assertEquals("", ResFormatProcess.formatWithRescriptStdin("/nonexistent/rescript", false, ""));
        // IOException preserves original code
        assertEquals("let x=1", ResFormatProcess.formatWithRescriptStdin("/nonexistent/rescript", false, "let x=1"));

        Path tempDir = Files.createTempDirectory("rescript-format-process-test");
        EditorSettingsExternalizable editorSettings = EditorSettingsExternalizable.getInstance();
        boolean prevEnsureNewLine = editorSettings.isEnsureNewLineAtEOF();
        try {
            // Empty stdout with exit 0 preserves code
            Path emptyStdoutStub = tempDir.resolve("empty-stdout.sh");
            Files.writeString(emptyStdoutStub, "#!/bin/sh\ncat > /dev/null\nexit 0\n", StandardCharsets.UTF_8);
            assertTrue(emptyStdoutStub.toFile().setExecutable(true));
            assertEquals("let x=1", ResFormatProcess.formatWithRescriptStdin(emptyStdoutStub.toString(), false, "let x=1"));

            // applyNewLineAtEOF true vs false when formatted output has no trailing newline
            Path noNewlineStub = tempDir.resolve("no-nl.sh");
            Files.writeString(noNewlineStub, "#!/bin/sh\ncat > /dev/null\nprintf 'let x = 1'\nexit 0\n", StandardCharsets.UTF_8);
            assertTrue(noNewlineStub.toFile().setExecutable(true));

            editorSettings.setEnsureNewLineAtEOF(true);
            assertEquals("let x = 1\n", ResFormatProcess.formatWithRescriptStdin(noNewlineStub.toString(), false, "let x=1"));

            editorSettings.setEnsureNewLineAtEOF(false);
            assertEquals("let x = 1", ResFormatProcess.formatWithRescriptStdin(noNewlineStub.toString(), false, "let x=1"));

            // ResFormatProcess.format: no binaries -> unchanged; empty code -> ""
            Path pNone = tempDir.resolve("fmtNone");
            Files.createDirectories(pNone.resolve("src"));
            Files.writeString(pNone.resolve("rescript.json"), "{\"name\":\"fmtNone\"}", StandardCharsets.UTF_8);
            Path srcNone = Files.writeString(pNone.resolve("src/A.res"), "let x=1", StandardCharsets.UTF_8);
            VirtualFile vfNone = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(srcNone);
            assertNotNull(vfNone);
            assertEquals("", formatProcess.format(vfNone, false, ""));
            assertEquals("let x=1", formatProcess.format(vfNone, false, "let x=1"));

            // ResFormatProcess.format: rescript stdin path
            Path pRes = tempDir.resolve("fmtRes");
            Path binRes = pRes.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(binRes);
            Files.createDirectories(pRes.resolve("src"));
            Files.writeString(pRes.resolve("rescript.json"), "{\"name\":\"fmtRes\"}", StandardCharsets.UTF_8);
            Path srcRes = Files.writeString(pRes.resolve("src/A.res"), "let x=1", StandardCharsets.UTF_8);
            Path resStub = binRes.resolve("rescript.exe");
            Files.writeString(resStub,
                    "#!/bin/sh\nif [ \"$1\" = \"format\" ] && [ \"$2\" = \"--stdin\" ]; then cat > /dev/null; printf 'let x = 1\\n'; exit 0; fi\nexit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(resStub.toFile().setExecutable(true));
            VirtualFile rootRes = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(pRes);
            assertNotNull(rootRes);
            rootRes.refresh(false, true);
            assertEquals("let x = 1\n", formatProcess.format(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(srcRes), false, "let x=1"));

            // ResFormatProcess.format: legacy bsc -format <tempFile> fallback path
            Path pBsc = tempDir.resolve("fmtBsc");
            Path binBsc = pBsc.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(binBsc);
            Files.createDirectories(pBsc.resolve("src"));
            Files.writeString(pBsc.resolve("rescript.json"), "{\"name\":\"fmtBsc\"}", StandardCharsets.UTF_8);
            Path srcBsc = Files.writeString(pBsc.resolve("src/A.res"), "let y=2", StandardCharsets.UTF_8);
            Path bscStub = binBsc.resolve("bsc.exe");
            Files.writeString(bscStub,
                    "#!/bin/sh\nif [ \"$1\" = \"-format\" ] && [ -f \"$2\" ]; then printf 'let y = 2\\n'; exit 0; fi\nexit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(bscStub.toFile().setExecutable(true));
            VirtualFile rootBsc = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(pBsc);
            assertNotNull(rootBsc);
            rootBsc.refresh(false, true);
            assertEquals("let y = 2", formatProcess.format(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(srcBsc), false, "let y=2"));
        } finally {
            editorSettings.setEnsureNewLineAtEOF(prevEnsureNewLine);
            deleteRecursively(tempDir);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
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
}
