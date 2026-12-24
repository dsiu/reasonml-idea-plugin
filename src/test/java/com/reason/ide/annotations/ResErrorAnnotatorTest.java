package com.reason.ide.annotations;

import com.intellij.openapi.vfs.*;
import com.intellij.testFramework.*;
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
}
