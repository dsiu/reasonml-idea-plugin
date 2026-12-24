package com.reason.ide.annotations;

import com.intellij.openapi.vfs.*;
import com.intellij.psi.*;
import com.intellij.testFramework.*;
import com.reason.comp.*;
import com.reason.comp.rescript.*;
import com.reason.ide.*;
import org.junit.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

public class ResErrorAnnotatorTest extends ORBasePlatformTestCase {
    @Override
    protected void setUp() throws Exception {
        super.setUp();
        ResErrorAnnotator.clearCompilerArgsCache();
    }

    @Test
    public void test_parse_and_filter_compiler_args_json() {
        String json = """
                {
                  "compiler_args": [
                    "-I",
                    "../ocaml",
                    "-runtime-path",
                    "/project/node_modules/@rescript/runtime",
                    "-bs-jsx",
                    "4",
                    "-bs-package-name",
                    "my-app",
                    "-bs-package-output",
                    "esmodule:src:.res.mjs",
                    "src/Demo.ast"
                  ],
                  "parser_args": ["-bs-jsx", "4", "src/Demo.res"]
                }
                """;

        List<String> parsed = ResErrorAnnotator.parseCompilerArgsJson(json);
        assertNotNull(parsed);
        List<String> filtered = ResErrorAnnotator.filterCompilerArgs(parsed);

        assertEquals(
                List.of(
                        "-I",
                        "../ocaml",
                        "-runtime-path",
                        "/project/node_modules/@rescript/runtime",
                        "-bs-jsx",
                        "4",
                        "-bs-package-name",
                        "my-app"),
                filtered);
    }

    @Test
    public void test_parse_compiler_args_malformed_json() {
        assertNull(ResErrorAnnotator.parseCompilerArgsJson("not json"));
        assertNull(ResErrorAnnotator.parseCompilerArgsJson("{}"));
        assertNull(ResErrorAnnotator.parseCompilerArgsJson("{\"compiler_args\": \"invalid\"}"));
    }

    @Test
    public void test_build_compile_arguments_no_duplicate_jsx_and_no_bin_annot() {
        List<String> v12BaseArgs = List.of("-I", "../ocaml", "-bs-jsx", "4", "-bs-jsx-mode", "automatic", "-bin-annot");
        List<String> built = ResErrorAnnotator.buildCompileArguments(
                v12BaseArgs, "4", "automatic", false, "/tmp/Demo.cmt", "/tmp/Demo.res");

        assertEquals(
                List.of("-I", "../ocaml", "-bs-jsx", "4", "-bs-jsx-mode", "automatic", "-o", "/tmp/Demo.cmt", "/tmp/Demo.res"),
                built);
        assertFalse(built.contains("-bin-annot"));
    }

    @Test
    public void test_build_compile_arguments_legacy_adds_jsx_and_uncurried() {
        List<String> legacyBaseArgs = List.of("-I", "src", "-bs-package-name", "legacy-app");
        List<String> built = ResErrorAnnotator.buildCompileArguments(
                legacyBaseArgs, "4", "automatic", true, "/tmp/App.cmt", "/tmp/App.res");

        assertEquals(
                List.of(
                        "-I", "src",
                        "-bs-package-name", "legacy-app",
                        "-bs-jsx", "4",
                        "-bs-jsx-mode", "automatic",
                        "-uncurried",
                        "-o", "/tmp/App.cmt",
                        "/tmp/App.res"),
                built);
        assertFalse(built.contains("-bin-annot"));
    }

    @Test
    public void test_should_use_compiler_args_detection() {
        LightVirtualFile compilerInfo = new LightVirtualFile("compiler-info.json", "{\"version\":\"12.3.1\"}");
        LightVirtualFile emptyNinja = new LightVirtualFile("build.ninja", "");
        LightVirtualFile populatedNinja = new LightVirtualFile("build.ninja", "rescript = 1\nrule mij\n");

        assertTrue(ResErrorAnnotator.shouldUseCompilerArgs(compilerInfo, populatedNinja));
        assertTrue(ResErrorAnnotator.shouldUseCompilerArgs(compilerInfo, emptyNinja));
        assertTrue(ResErrorAnnotator.shouldUseCompilerArgs(null, null));
        assertTrue(ResErrorAnnotator.shouldUseCompilerArgs(null, emptyNinja));
        assertFalse(ResErrorAnnotator.shouldUseCompilerArgs(null, populatedNinja));
    }

    @Test
    public void test_compiler_args_cache_and_invalidation() {
        LightVirtualFile contentRoot = new LightVirtualFile("project");
        LightVirtualFile configFile = new LightVirtualFile("rescript.json", "{\"name\":\"app\"}");
        LightVirtualFile compilerInfo = new LightVirtualFile("compiler-info.json", "{\"version\":\"12.3.1\"}");

        AtomicInteger calls = new AtomicInteger(0);
        String json1 = "{\"compiler_args\":[\"-I\",\"../ocaml\",\"-bs-package-output\",\"esmodule:src:.res.mjs\",\"src/App.ast\"]}";
        String json2 = "{\"compiler_args\":[\"-I\",\"../ocaml\",\"-bs-jsx\",\"4\",\"src/App.ast\"]}";

        List<String> first = ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, compilerInfo, "src/App.res", () -> {
            calls.incrementAndGet();
            return json1;
        });
        assertEquals(List.of("-I", "../ocaml"), first);
        assertEquals(1, calls.get());

        // Second call with unchanged stamps hits cache
        List<String> second = ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, compilerInfo, "src/App.res", () -> {
            calls.incrementAndGet();
            return json2;
        });
        assertEquals(List.of("-I", "../ocaml"), second);
        assertEquals(1, calls.get());

        // Mutating rescript.json invalidates cache
        configFile.setContent(null, "{\"name\":\"app\",\"jsx\":{\"version\":4}}", true);
        List<String> third = ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, compilerInfo, "src/App.res", () -> {
            calls.incrementAndGet();
            return json2;
        });
        assertEquals(List.of("-I", "../ocaml", "-bs-jsx", "4"), third);
        assertEquals(2, calls.get());

        // Mutating compiler-info.json invalidates cache
        compilerInfo.setContent(null, "{\"version\":\"12.3.1\",\"generated_at\":\"2\"}", true);
        List<String> fourth = ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, compilerInfo, "src/App.res", () -> {
            calls.incrementAndGet();
            return json1;
        });
        assertEquals(List.of("-I", "../ocaml"), fourth);
        assertEquals(3, calls.get());
    }

    @Test
    public void test_v12_proto_end_to_end_and_cached_perf() throws Exception {
        String protoDirPath = System.getProperty("rescript.v12.proto.dir");
        if (protoDirPath == null || protoDirPath.isBlank()) {
            protoDirPath = System.getenv("RESCRIPT_V12_PROTO");
        }
        Assume.assumeTrue("Set RESCRIPT_V12_PROTO to a local ReScript v12 project directory", protoDirPath != null && !protoDirPath.isBlank());
        File protoDir = new File(protoDirPath);
        Assume.assumeTrue("RESCRIPT_V12_PROTO directory not present", protoDir.isDirectory());

        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        Assume.assumeTrue("Unsupported platform for native ReScript binary", platformPkg != null);
        File rescriptBin = new File(protoDir, "node_modules/" + platformPkg + "/bin/rescript.exe");
        File bscBin = new File(protoDir, "node_modules/" + platformPkg + "/bin/bsc.exe");
        File libBsDir = new File(protoDir, "lib/bs");
        Assume.assumeTrue("rescript.exe / bsc.exe not present", rescriptBin.isFile() && bscBin.isFile());

        VirtualFile contentRoot = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(protoDir);
        assertNotNull(contentRoot);
        VirtualFile configFile = contentRoot.findChild("rescript.json");
        VirtualFile compilerInfo = contentRoot.findFileByRelativePath("lib/bs/compiler-info.json");
        assertNotNull(configFile);
        assertNotNull(compilerInfo);

        List<String> args = ResErrorAnnotator.getCompilerArgs(
                contentRoot, configFile, compilerInfo, rescriptBin.getPath(), "src/Demo.res");
        assertNotNull(args);
        assertTrue(args.contains("-I"));
        assertTrue(args.contains("-runtime-path"));
        assertTrue(args.contains("-bs-jsx"));
        assertFalse(args.contains("-bs-package-output"));
        assertFalse(args.stream().anyMatch(a -> a.endsWith(".ast")));

        Path tempDir = Files.createTempDirectory("res-v12-annotator-test");
        try {
            // 1. Valid file -> zero diagnostics
            Path validFile = tempDir.resolve("Valid.res");
            Files.writeString(validFile, "let x = 1 + 2\n", StandardCharsets.UTF_8);
            List<String> validArgs = ResErrorAnnotator.buildCompileArguments(
                    args, "4", null, false, tempDir.resolve("Valid.cmt").toString(), validFile.toString());
            List<OutputInfo> validResult = ResErrorAnnotator.compile(bscBin.getPath(), validArgs, libBsDir);
            assertEmpty(validResult);

            // 2. Type error -> isError == true
            Path errFile = tempDir.resolve("TypeErr.res");
            Files.writeString(errFile, "let x: int = \"hello\"\n", StandardCharsets.UTF_8);
            List<String> errArgs = ResErrorAnnotator.buildCompileArguments(
                    args, "4", null, false, tempDir.resolve("TypeErr.cmt").toString(), errFile.toString());
            List<OutputInfo> errResult = ResErrorAnnotator.compile(bscBin.getPath(), errArgs, libBsDir);
            assertSize(1, errResult);
            assertTrue(errResult.getFirst().isError);
            assertEquals(1, errResult.getFirst().lineStart);
            assertEquals(14, errResult.getFirst().colStart);
            assertEquals(20, errResult.getFirst().colEnd);

            // 3. Warning -> isError == false
            Path warnFile = tempDir.resolve("Warn.res");
            Files.writeString(warnFile, "let f = (a, b) => a + 1\n", StandardCharsets.UTF_8);
            List<String> warnArgs = ResErrorAnnotator.buildCompileArguments(
                    args, "4", null, false, tempDir.resolve("Warn.cmt").toString(), warnFile.toString());
            List<OutputInfo> warnResult = ResErrorAnnotator.compile(bscBin.getPath(), warnArgs, libBsDir);
            assertSize(1, warnResult);
            assertFalse(warnResult.getFirst().isError);
            assertEquals(1, warnResult.getFirst().lineStart);
            assertEquals(13, warnResult.getFirst().colStart);
            assertTrue(warnResult.getFirst().message.contains("unused variable b."));

            // 4. Cached annotator perf (10 iterations on valid file with cached compiler_args)
            long[] samplesMs = new long[10];
            for (int i = 0; i < samplesMs.length; i++) {
                long startNs = System.nanoTime();
                List<String> cachedArgs = ResErrorAnnotator.getCompilerArgs(
                        contentRoot, configFile, compilerInfo, rescriptBin.getPath(), "src/Demo.res");
                assertNotNull(cachedArgs);
                List<String> runArgs = ResErrorAnnotator.buildCompileArguments(
                        cachedArgs, "4", null, false, tempDir.resolve("Valid.cmt").toString(), validFile.toString());
                List<OutputInfo> runResult = ResErrorAnnotator.compile(bscBin.getPath(), runArgs, libBsDir);
                assertEmpty(runResult);
                samplesMs[i] = (System.nanoTime() - startNs) / 1_000_000L;
            }
            Arrays.sort(samplesMs);
            long p95Ms = samplesMs[(int) Math.ceil(samplesMs.length * 0.95) - 1];
            System.out.println("Cached ResErrorAnnotator v12 p95 wall time: " + p95Ms + " ms (samples=" + Arrays.toString(samplesMs) + ")");
            assertTrue("Expected cached annotator p95 < 50ms, got " + p95Ms + "ms", p95Ms < 50);
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }

    @Test
    public void test_parse_compiler_args_non_object_and_non_primitive_items() {
        assertNull(ResErrorAnnotator.parseCompilerArgsJson("[1, 2, 3]"));
        assertNull(ResErrorAnnotator.parseCompilerArgsJson("\"just a string\""));
        assertNull(ResErrorAnnotator.parseCompilerArgsJson("42"));

        List<String> parsed = ResErrorAnnotator.parseCompilerArgsJson(
                "{\"compiler_args\": [\"-I\", {\"nested\": 1}, [\"arr\"], null, \"src\"]}");
        assertEquals(List.of("-I", "src"), parsed);
    }

    @Test
    public void test_filter_compiler_args_edge_cases() {
        // Strips -bin-annot, handles trailing -bs-package-output safely, preserves non-final .ast
        List<String> raw = List.of("keep.ast", "-bin-annot", "-I", "src", "-bs-package-output");
        assertEquals(List.of("keep.ast", "-I", "src"), ResErrorAnnotator.filterCompilerArgs(raw));

        // Strips final .ast while keeping earlier .ast
        List<String> rawWithFinalAst = List.of("first.ast", "-I", "src", "last.ast");
        assertEquals(List.of("first.ast", "-I", "src"), ResErrorAnnotator.filterCompilerArgs(rawWithFinalAst));
    }

    @Test
    public void test_build_compile_arguments_deduplicates_uncurried() {
        List<String> baseArgs = List.of("-I", "src", "-uncurried");
        List<String> built = ResErrorAnnotator.buildCompileArguments(
                baseArgs, null, null, true, "/tmp/App.cmt", "/tmp/App.res");

        assertEquals(List.of("-I", "src", "-uncurried", "-o", "/tmp/App.cmt", "/tmp/App.res"), built);
        assertEquals(1, built.stream().filter("-uncurried"::equals).count());
    }

    @Test
    public void test_should_use_compiler_args_when_compiler_info_is_directory() {
        VirtualFile marker = myFixture.addFileToProject("dirInfo/lib/bs/compiler-info.json/dummy.txt", "").getVirtualFile();
        VirtualFile compilerInfoDir = marker.getParent();
        assertTrue(compilerInfoDir.isDirectory());

        LightVirtualFile populatedNinja = new LightVirtualFile("build.ninja", "rescript = 1\nrule mij\n");
        assertFalse(ResErrorAnnotator.shouldUseCompilerArgs(compilerInfoDir, populatedNinja));
    }

    @Test
    public void test_get_compiler_args_null_or_invalid_not_cached_and_null_compiler_info() {
        LightVirtualFile contentRoot = new LightVirtualFile("project");
        LightVirtualFile configFile = new LightVirtualFile("rescript.json", "{\"name\":\"app\"}");
        AtomicInteger calls = new AtomicInteger(0);

        // Supplier returns null -> not cached
        assertNull(ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, null, "src/A.res", () -> {
            calls.incrementAndGet();
            return null;
        }));
        assertEquals(1, calls.get());

        // Supplier returns invalid JSON -> not cached
        assertNull(ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, null, "src/A.res", () -> {
            calls.incrementAndGet();
            return "{not valid json";
        }));
        assertEquals(2, calls.get());

        // Supplier returns valid JSON with compilerInfoFile == null -> cached
        List<String> valid = ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, null, "src/A.res", () -> {
            calls.incrementAndGet();
            return "{\"compiler_args\":[\"-I\",\"src\",\"src/A.ast\"]}";
        });
        assertEquals(List.of("-I", "src"), valid);
        assertEquals(3, calls.get());

        // Cached hit with compilerInfoFile == null
        List<String> cached = ResErrorAnnotator.getCompilerArgs(contentRoot, configFile, null, "src/A.res", () -> {
            calls.incrementAndGet();
            return "{\"compiler_args\":[\"-I\",\"other\"]}";
        });
        assertEquals(List.of("-I", "src"), cached);
        assertEquals(3, calls.get());
    }

    @Test
    public void test_invoke_compiler_args_and_compile_with_portable_stubs() throws IOException {
        Path tempDir = Files.createTempDirectory("res-annotator-stubs-test");
        try {
            Files.writeString(tempDir.resolve("rescript.json"), "{\"name\":\"stub\"}", StandardCharsets.UTF_8);
            Path compilerInfoPath = tempDir.resolve("compiler-info.json");
            Files.writeString(compilerInfoPath, "{\"version\":\"12.0.0\"}", StandardCharsets.UTF_8);

            // Success stub for rescript compiler-args
            Path okRescript = tempDir.resolve("rescript-ok.sh");
            Files.writeString(okRescript,
                    "#!/bin/sh\n" +
                            "if [ \"$1\" = \"compiler-args\" ]; then\n" +
                            "  echo '{\"compiler_args\":[\"-I\",\"../ocaml\",\"-bs-package-output\",\"esmodule:src:.res.mjs\",\"src/App.ast\"]}'\n" +
                            "  exit 0\n" +
                            "fi\nexit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(okRescript.toFile().setExecutable(true));

            // Failing stub for rescript compiler-args
            Path failRescript = tempDir.resolve("rescript-fail.sh");
            Files.writeString(failRescript, "#!/bin/sh\nexit 1\n", StandardCharsets.UTF_8);
            assertTrue(failRescript.toFile().setExecutable(true));

            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile configVf = rootVf.findChild("rescript.json");
            VirtualFile infoVf = rootVf.findChild("compiler-info.json");
            assertNotNull(configVf);
            assertNotNull(infoVf);

            List<String> args = ResErrorAnnotator.getCompilerArgs(rootVf, configVf, infoVf, okRescript.toString(), "src/App.res");
            assertEquals(List.of("-I", "../ocaml"), args);

            assertNull(ResErrorAnnotator.getCompilerArgs(rootVf, configVf, infoVf, failRescript.toString(), "src/Fail.res"));
            assertNull(ResErrorAnnotator.getCompilerArgs(rootVf, configVf, infoVf, tempDir.resolve("missing").toString(), "src/Missing.res"));

            // Compile stubs: success (empty stderr), non-zero exit with diagnostic, missing binary
            Path bscOk = tempDir.resolve("bsc-ok.sh");
            Files.writeString(bscOk, "#!/bin/sh\nexit 0\n", StandardCharsets.UTF_8);
            assertTrue(bscOk.toFile().setExecutable(true));
            assertEmpty(ResErrorAnnotator.compile(bscOk.toString(), List.of("-I", "src"), tempDir.toFile()));

            Path bscErr = tempDir.resolve("bsc-err.sh");
            Files.writeString(bscErr,
                    "#!/bin/sh\n" +
                            "cat <<'EOF' >&2\n" +
                            "\n" +
                            "  We've found a bug for you!\n" +
                            "  /tmp/App.res:1:5-10\n" +
                            "\n" +
                            "  1 │ let x: int = \"bad\"\n" +
                            "\n" +
                            "  This has type: string\n" +
                            "EOF\n" +
                            "exit 2\n",
                    StandardCharsets.UTF_8);
            assertTrue(bscErr.toFile().setExecutable(true));
            List<OutputInfo> diag = ResErrorAnnotator.compile(bscErr.toString(), List.of("-I", "src"), tempDir.toFile());
            assertSize(1, diag);
            assertTrue(diag.getFirst().isError);
            assertEquals("/tmp/App.res", diag.getFirst().path);
            assertEquals(1, diag.getFirst().lineStart);
            assertEquals(5, diag.getFirst().colStart);
            assertEquals(10, diag.getFirst().colEnd);
            assertEquals("This has type: string", diag.getFirst().message);

            assertEmpty(ResErrorAnnotator.compile(tempDir.resolve("no-such-bsc").toString(), List.of(), tempDir.toFile()));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }

    @Test
    public void test_collect_information_null_guards_v12_and_legacy_ninja() throws IOException {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull("Host @rescript platform package should be detected", platformPkg);
        ResCompiler resCompiler = getProject().getService(ResCompiler.class);

        // 1. Null guard: missing lib/bs directory -> null
        PsiFile noLibPsi = myFixture.addFileToProject("noLibBs/src/A.res", "let x = 1");
        VirtualFile noLibConfig = myFixture.addFileToProject("noLibBs/rescript.json", "{\"name\":\"nolib\"}").getVirtualFile();
        myFixture.openFileInEditor(noLibPsi.getVirtualFile());
        ResResolvedCompiler noLibCompiler = new ResResolvedCompiler(resCompiler, noLibConfig, null);
        assertNull(ResErrorAnnotator.collectInformation(noLibCompiler, myFixture.getEditor(), noLibPsi));

        // 2. Null guard: v12 path with missing rescript binary -> null
        PsiFile noBinPsi = myFixture.addFileToProject("v12NoBin/src/A.res", "let x = 1");
        VirtualFile noBinConfig = myFixture.addFileToProject("v12NoBin/rescript.json", "{\"name\":\"nobin\"}").getVirtualFile();
        myFixture.addFileToProject("v12NoBin/lib/bs/compiler-info.json", "{\"version\":\"12.0.0\"}");
        myFixture.openFileInEditor(noBinPsi.getVirtualFile());
        ResResolvedCompiler noBinCompiler = new ResResolvedCompiler(resCompiler, noBinConfig, null);
        assertNull(ResErrorAnnotator.collectInformation(noBinCompiler, myFixture.getEditor(), noBinPsi));

        // 3. Legacy build.ninja path (no compiler-info.json, populated build.ninja)
        String ninjaContent = "rescript = 1\n" +
                "rule mij\n" +
                "  command = \"bsc\" -I src -bs-package-name legacy-app -bs-v $g_finger $i\n" +
                "  dyndep = 1\n" +
                "rule mij_dev\n" +
                "  command = \"bsc\" -I test -bs-package-name legacy-app -bs-v $g_finger $i\n" +
                "  dyndep = 1\n";
        VirtualFile legacyConfig = myFixture.addFileToProject("legacyNinja/bsconfig.json",
                "{\"name\":\"legacy-app\",\"sources\":[{\"dir\":\"src\"},{\"dir\":\"test\",\"type\":\"dev\"}],\"jsx\":{\"version\":4,\"mode\":\"automatic\"}}").getVirtualFile();
        myFixture.addFileToProject("legacyNinja/lib/bs/build.ninja", ninjaContent);
        PsiFile legacySrcPsi = myFixture.addFileToProject("legacyNinja/src/Main.res", "let x = 1");
        PsiFile legacyDevPsi = myFixture.addFileToProject("legacyNinja/test/MainTest.res", "let y = 2");

        ResResolvedCompiler legacyCompiler = new ResResolvedCompiler(resCompiler, legacyConfig, null);
        myFixture.openFileInEditor(legacySrcPsi.getVirtualFile());
        ORErrorAnnotator.InitialInfo<ResResolvedCompiler> legacyInfo =
                ResErrorAnnotator.collectInformation(legacyCompiler, myFixture.getEditor(), legacySrcPsi);
        assertNotNull(legacyInfo);
        assertEquals(List.of("-I", "src", "-bs-package-name", "legacy-app"), legacyInfo.arguments);
        assertEquals("4", legacyInfo.jsxVersion);
        assertEquals("automatic", legacyInfo.jsxMode);
        assertTrue(legacyInfo.uncurried);

        myFixture.openFileInEditor(legacyDevPsi.getVirtualFile());
        ORErrorAnnotator.InitialInfo<ResResolvedCompiler> legacyDevInfo =
                ResErrorAnnotator.collectInformation(legacyCompiler, myFixture.getEditor(), legacyDevPsi);
        assertNotNull(legacyDevInfo);
        assertEquals(List.of("-I", "test", "-bs-package-name", "legacy-app"), legacyDevInfo.arguments);

        // 4. v12 compiler-info.json path with executable stub
        Path tempDir = Files.createTempDirectory("res-collect-v12-test");
        try {
            Files.createDirectories(tempDir.resolve("src"));
            Files.createDirectories(tempDir.resolve("lib/bs"));
            Path binDir = tempDir.resolve("node_modules/" + platformPkg + "/bin");
            Files.createDirectories(binDir);

            Files.writeString(tempDir.resolve("rescript.json"),
                    "{\"name\":\"v12-collect\",\"jsx\":{\"version\":4}}", StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("lib/bs/compiler-info.json"),
                    "{\"version\":\"12.3.1\"}", StandardCharsets.UTF_8);
            Path srcPath = Files.writeString(tempDir.resolve("src/Demo.res"), "let x = 1\n", StandardCharsets.UTF_8);

            Path resStub = binDir.resolve("rescript.exe");
            Files.writeString(resStub,
                    "#!/bin/sh\n" +
                            "if [ \"$1\" = \"compiler-args\" ]; then\n" +
                            "  echo '{\"compiler_args\":[\"-I\",\"../ocaml\",\"-bs-jsx\",\"4\",\"-bs-package-output\",\"esmodule:src:.res.mjs\",\"src/Demo.ast\"]}'\n" +
                            "  exit 0\n" +
                            "fi\nexit 1\n",
                    StandardCharsets.UTF_8);
            assertTrue(resStub.toFile().setExecutable(true));

            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);

            VirtualFile v12ConfigVf = rootVf.findChild("rescript.json");
            VirtualFile v12SrcVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(srcPath);
            assertNotNull(v12ConfigVf);
            assertNotNull(v12SrcVf);

            PsiFile v12Psi = PsiManager.getInstance(getProject()).findFile(v12SrcVf);
            assertNotNull(v12Psi);
            ResResolvedCompiler v12Compiler = new ResResolvedCompiler(resCompiler, v12ConfigVf, null);

            ORErrorAnnotator.InitialInfo<ResResolvedCompiler> v12Info =
                    ResErrorAnnotator.collectInformation(v12Compiler, myFixture.getEditor(), v12Psi);
            assertNotNull(v12Info);
            assertEquals(List.of("-I", "../ocaml", "-bs-jsx", "4"), v12Info.arguments);
            assertEquals("4", v12Info.jsxVersion);
            assertTrue(v12Info.uncurried);

            // Null guard: file outside contentRoot -> relativePath == null -> returns null
            assertNull(ResErrorAnnotator.collectInformation(v12Compiler, myFixture.getEditor(), legacySrcPsi));
        } finally {
            com.intellij.openapi.util.io.FileUtil.delete(tempDir.toFile());
        }
    }
}
