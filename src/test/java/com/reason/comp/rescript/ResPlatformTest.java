package com.reason.comp.rescript;

import com.intellij.openapi.vfs.*;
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
