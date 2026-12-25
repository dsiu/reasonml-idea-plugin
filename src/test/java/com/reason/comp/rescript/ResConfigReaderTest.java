package com.reason.comp.rescript;

import com.intellij.openapi.vfs.*;
import com.intellij.psi.*;
import com.intellij.testFramework.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.ide.*;
import com.reason.ide.js.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;

@RunWith(JUnit4.class)
public class ResConfigReaderTest extends ORBasePlatformTestCase {
    private static String buildFiftyDepRescriptJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"name\": \"my-rescript-v12-app\",\n");
        sb.append("  \"namespace\": true,\n");
        sb.append("  \"sources\": [\n");
        sb.append("    {\"dir\": \"src\", \"subdirs\": true},\n");
        sb.append("    {\"dir\": \"test\", \"type\": \"dev\"}\n");
        sb.append("  ],\n");
        sb.append("  \"suffix\": \".res.mjs\",\n");
        sb.append("  \"jsx\": {\"version\": 4, \"module\": \"react\", \"preserve\": true},\n");
        sb.append("  \"dependencies\": [\n");
        for (int i = 0; i < 50; i++) {
            sb.append("    \"@org/rescript-dep-").append(i).append("\"");
            if (i < 49) {
                sb.append(",");
            }
            sb.append("\n");
        }
        sb.append("  ],\n");
        sb.append("  \"dev-dependencies\": [\"@rescript/test-utils\", \"@org/dev-helper\"],\n");
        sb.append("  \"compiler-flags\": [\"-open RescriptCore\", \"-w +A\"],\n");
        sb.append("  \"warnings\": {\"number\": \"+A-42-48\", \"error\": \"+101\"},\n");
        sb.append("  \"experimental-features\": {\"LetUnwrap\": true},\n");
        sb.append("  \"external-stdlib\": \"@rescript/std\"\n");
        sb.append("}\n");
        return sb.toString();
    }

    @Test
    public void testReadV12RescriptJson() {
        VirtualFile configFile = new LightVirtualFile("rescript.json", buildFiftyDepRescriptJson());
        BsConfig config = ResConfigReader.read(configFile);

        assertEquals("my-rescript-v12-app", config.getName());
        assertTrue(config.hasNamespace());
        assertEquals("MyRescriptV12App", config.getNamespace());
        assertContainsElements(config.getSources(), "src");
        assertContainsElements(config.getDevSources(), "test");
        assertEquals(".res.mjs", config.getSuffix());
        assertEquals("4", config.getJsxVersion());
        assertEquals("react", config.getJsxModule());
        assertTrue(config.isJsxPreserve());
        assertNull(config.getJsxMode());
        assertSize(50, config.getDependencies());
        assertContainsElements(config.getDependencies(), "@org/rescript-dep-0", "@org/rescript-dep-49");
        assertSize(2, config.getDevDependencies());
        assertContainsElements(config.getDevDependencies(), "@rescript/test-utils", "@org/dev-helper");
        assertContainsElements(config.getBscFlags(), "-open RescriptCore", "-w +A");
        assertContainsElements(config.getOpenedDeps(), "RescriptCore");
        assertEquals("+A-42-48", config.getWarningsNumber());
        assertEquals("+101", config.getWarningsError());
        assertTrue(config.isLetUnwrapEnabled());
        assertEquals("@rescript/std", config.getExternalStdlib());
    }

    @Test
    public void testReadV11RescriptJson() {
        String v11Json = "{" +
                "\"name\": \"v11-app\"," +
                "\"sources\": \"src\"," +
                "\"suffix\": \".res.js\"," +
                "\"jsx\": {\"version\": 4, \"mode\": \"automatic\"}," +
                "\"bs-dependencies\": [\"@rescript/core\", \"@rescript/react\"]," +
                "\"bs-dev-dependencies\": [\"rescript-vitest\"]," +
                "\"bsc-flags\": [\"-open RescriptCore\"]" +
                "}";
        BsConfig config = ResConfigReader.read(new LightVirtualFile("rescript.json", v11Json));

        assertEquals("v11-app", config.getName());
        assertEquals(".res.js", config.getSuffix());
        assertEquals("4", config.getJsxVersion());
        assertEquals("automatic", config.getJsxMode());
        assertNull(config.getJsxModule());
        assertFalse(config.isJsxPreserve());
        assertContainsElements(config.getDependencies(), "@rescript/core", "@rescript/react");
        assertContainsElements(config.getDevDependencies(), "rescript-vitest");
        assertContainsElements(config.getOpenedDeps(), "RescriptCore");
    }

    @Test
    public void testImplicitRescriptRuntimeRegisteredWhenPresent() {
        myFixture.addFileToProject("withRuntime/node_modules/@rescript/runtime/lib/ocaml/Stdlib.resi", "");
        PsiFile configPsi = myFixture.addFileToProject("withRuntime/rescript.json",
                "{\"name\": \"v12-runtime\", \"dependencies\": [\"@rescript/react\"]}");

        BsConfig config = ResConfigReader.read(configPsi.getVirtualFile());
        assertContainsElements(config.getDependencies(), "@rescript/react", ORConstants.RESCRIPT_RUNTIME_DEPENDENCY);
        assertSize(2, config.getDependencies());

        // External sources include lib/ocaml for Stdlib/Belt
        BsConfig externalConfig = ResConfigReader.read(configPsi.getVirtualFile(), true);
        assertContainsElements(externalConfig.getSources(), "lib/ocaml");
    }

    @Test
    public void testImplicitRescriptRuntimeNotRegisteredWhenAbsent() {
        PsiFile configPsi = myFixture.addFileToProject("noRuntime/bsconfig.json",
                "{\"name\": \"legacy-bs\", \"bs-dependencies\": [\"reason-react\"]}");

        BsConfig config = BsConfigReader.read(configPsi.getVirtualFile());
        assertContainsElements(config.getDependencies(), "reason-react");
        assertSize(1, config.getDependencies());
        assertFalse(config.getDependencies().contains(ORConstants.RESCRIPT_RUNTIME_DEPENDENCY));
    }

    @Test
    public void testImplicitRescriptRuntimeDeduplicatedWhenExplicit() {
        myFixture.addFileToProject("explicitRuntime/node_modules/@rescript/runtime/package.json", "{}");
        PsiFile configPsi = myFixture.addFileToProject("explicitRuntime/rescript.json",
                "{\"name\": \"v12-explicit\", \"dependencies\": [\"@rescript/runtime\"]}");

        BsConfig config = ResConfigReader.read(configPsi.getVirtualFile());
        assertContainsElements(config.getDependencies(), ORConstants.RESCRIPT_RUNTIME_DEPENDENCY);
        assertSize(1, config.getDependencies());
    }

    @Test
    public void testImplicitRescriptRuntimeIgnoredWhenNotDirectory() {
        myFixture.addFileToProject("fileRuntime/node_modules/@rescript/runtime", "plain file, not a directory");
        PsiFile configPsi = myFixture.addFileToProject("fileRuntime/rescript.json",
                "{\"name\": \"v12-file-runtime\", \"dependencies\": [\"@rescript/react\"]}");

        BsConfig config = ResConfigReader.read(configPsi.getVirtualFile());
        assertContainsElements(config.getDependencies(), "@rescript/react");
        assertSize(1, config.getDependencies());
        assertFalse(config.getDependencies().contains(ORConstants.RESCRIPT_RUNTIME_DEPENDENCY));
    }

    @Test
    public void testJsIconProviderRecognizesBsAndResSuffixes() {
        assertTrue(JsIconProvider.isBsJsFileName("App.bs.js"));
        assertTrue(JsIconProvider.isBsJsFileName("App.res.mjs"));
        assertTrue(JsIconProvider.isBsJsFileName("App.res.js"));
        assertTrue(JsIconProvider.isBsJsFileName("App.res.cjs"));

        assertFalse(JsIconProvider.isBsJsFileName("App.js"));
        assertFalse(JsIconProvider.isBsJsFileName("App.mjs"));
        assertFalse(JsIconProvider.isBsJsFileName("App.cjs"));
        assertFalse(JsIconProvider.isBsJsFileName("App.bs.ts"));
        assertFalse(JsIconProvider.isBsJsFileName("res.mjs"));
        assertFalse(JsIconProvider.isBsJsFileName("bs.js"));
        assertFalse(JsIconProvider.isBsJsFileName("App.res.mjs.map"));

        JsIconProvider iconProvider = new JsIconProvider();
        PsiFile bsJs = myFixture.addFileToProject("icons/App.bs.js", "export const x = 1;");
        PsiFile resMjs = myFixture.addFileToProject("icons/App.res.mjs", "export const x = 1;");
        PsiFile resJs = myFixture.addFileToProject("icons/App.res.js", "export const x = 1;");
        PsiFile resCjs = myFixture.addFileToProject("icons/App.res.cjs", "exports.x = 1;");
        PsiFile plainJs = myFixture.addFileToProject("icons/App.js", "export const x = 1;");
        PsiFile resFile = myFixture.addFileToProject("icons/App.res", "let x = 1");

        assertEquals(ORIcons.BS_FILE, iconProvider.getIcon(bsJs, 0));
        assertEquals(ORIcons.BS_FILE, iconProvider.getIcon(resMjs, 0));
        assertEquals(ORIcons.BS_FILE, iconProvider.getIcon(resJs, 0));
        assertEquals(ORIcons.BS_FILE, iconProvider.getIcon(resCjs, 0));
        assertNull(iconProvider.getIcon(plainJs, 0));
        assertNull(iconProvider.getIcon(resFile, 0));
    }

    @Test
    public void testPerfReadFiftyDependencies() {
        VirtualFile configFile = new LightVirtualFile("rescript.json", buildFiftyDepRescriptJson());

        // Warmup
        for (int i = 0; i < 200; i++) {
            ResConfigReader.read(configFile);
        }

        int iterations = 1000;
        long[] durationsNs = new long[iterations];
        for (int i = 0; i < iterations; i++) {
            long start = System.nanoTime();
            BsConfig config = ResConfigReader.read(configFile);
            durationsNs[i] = System.nanoTime() - start;
            assertEquals("my-rescript-v12-app", config.getName());
            assertSize(50, config.getDependencies());
        }

        Arrays.sort(durationsNs);
        long p50 = durationsNs[(int) (iterations * 0.50)];
        long p95 = durationsNs[(int) (iterations * 0.95)];
        long p99 = durationsNs[(int) (iterations * 0.99)];
        long total = 0;
        for (long d : durationsNs) {
            total += d;
        }
        System.out.printf("PERF ResConfigReader.read() 50-dep rescript.json (N=%d): p50=%.3fms p95=%.3fms p99=%.3fms total=%.1fms%n",
                iterations, p50 / 1_000_000.0, p95 / 1_000_000.0, p99 / 1_000_000.0, total / 1_000_000.0);
    }

    @Test
    public void testPinnedDependencies() {
        String rescriptJson = "{" +
                "\"name\": \"monorepo-app\"," +
                "\"dependencies\": [\"@acme/shared\", \"@rescript/react\"]," +
                "\"pinned-dependencies\": [\"@acme/shared\", \"@acme/ui\"]" +
                "}";
        BsConfig resConfig = ResConfigReader.read(new LightVirtualFile("rescript.json", rescriptJson));
        assertContainsElements(resConfig.getPinnedDependencies(), "@acme/shared", "@acme/ui");
        assertSize(2, resConfig.getPinnedDependencies());
        assertSize(2, resConfig.getDependencies());
        assertEmpty(resConfig.getDevDependencies());

        String bsJson = "{" +
                "\"name\": \"v11-workspace-app\"," +
                "\"bs-dependencies\": [\"@acme/core\"]," +
                "\"pinned-dependencies\": [\"@acme/core\"]" +
                "}";
        BsConfig bsConfig = BsConfigReader.read(new LightVirtualFile("bsconfig.json", bsJson));
        assertContainsElements(bsConfig.getPinnedDependencies(), "@acme/core");
        assertSize(1, bsConfig.getPinnedDependencies());

        BsConfig emptyConfig = ResConfigReader.read(new LightVirtualFile("rescript.json", "{\"name\": \"no-pinned\"}"));
        assertEmpty(emptyConfig.getPinnedDependencies());

        BsConfig malformedConfig = ResConfigReader.read(new LightVirtualFile("rescript.json",
                "{\"name\": \"bad-pinned\", \"pinned-dependencies\": [\"ok\", \"\", 42, null]}"));
        assertContainsElements(malformedConfig.getPinnedDependencies(), "ok");
        assertSize(1, malformedConfig.getPinnedDependencies());

        BsConfig nonArrayConfig = ResConfigReader.read(new LightVirtualFile("rescript.json",
                "{\"name\": \"non-array\", \"pinned-dependencies\": {\"a\": true}}"));
        assertEmpty(nonArrayConfig.getPinnedDependencies());
    }

    @Test
    public void testImplicitRescriptRuntimeHoistedInMonorepo() {
        myFixture.addFileToProject("monorepo/node_modules/@rescript/runtime/lib/ocaml/Stdlib.resi", "");
        PsiFile configPsi = myFixture.addFileToProject("monorepo/packages/app/rescript.json",
                "{\"name\": \"@acme/app\", \"dependencies\": [\"@acme/shared\"], \"pinned-dependencies\": [\"@acme/shared\"]}");

        BsConfig config = BsConfigReader.read(configPsi.getVirtualFile());
        assertContainsElements(config.getDependencies(), "@acme/shared", ORConstants.RESCRIPT_RUNTIME_DEPENDENCY);
        assertSize(2, config.getDependencies());
        assertContainsElements(config.getPinnedDependencies(), "@acme/shared");
        assertSize(1, config.getPinnedDependencies());
    }

    @Test
    public void testHoistedRescriptRuntimeOnRealDiskLayout() throws IOException {
        Path tempRoot = Files.createTempDirectory("rescript-monorepo-config-test");
        try {
            Path monorepoRoot = tempRoot.resolve("monorepo");
            Path runtimeTarget = monorepoRoot.resolve("node_modules/@rescript/runtime");
            String protoEnv = System.getenv("RESCRIPT_V12_PROTO");
            Path protoRuntime = protoEnv != null ? Paths.get(protoEnv, "node_modules/@rescript/runtime") : null;
            if (protoRuntime != null && Files.isDirectory(protoRuntime)) {
                Files.createDirectories(runtimeTarget.getParent());
                Files.createSymbolicLink(runtimeTarget, protoRuntime);
            } else {
                Files.createDirectories(runtimeTarget);
                Files.writeString(runtimeTarget.resolve("package.json"), "{\"name\":\"@rescript/runtime\"}", StandardCharsets.UTF_8);
            }

            Path appDir = monorepoRoot.resolve("packages/app");
            Files.createDirectories(appDir);
            Path configPath = appDir.resolve("rescript.json");
            Files.writeString(configPath,
                    "{\"name\":\"@acme/app\",\"dependencies\":[\"@acme/shared\"],\"pinned-dependencies\":[\"@acme/shared\"]}",
                    StandardCharsets.UTF_8);

            VirtualFile configVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(configPath);
            assertNotNull(configVf);

            BsConfig config = BsConfigReader.read(configVf);
            assertContainsElements(config.getDependencies(), "@acme/shared", ORConstants.RESCRIPT_RUNTIME_DEPENDENCY);
            assertSize(2, config.getDependencies());
            assertContainsElements(config.getPinnedDependencies(), "@acme/shared");
            assertSize(1, config.getPinnedDependencies());

            Path legacyDir = tempRoot.resolve("legacy/packages/app");
            Files.createDirectories(legacyDir);
            Path legacyConfigPath = legacyDir.resolve("bsconfig.json");
            Files.writeString(legacyConfigPath,
                    "{\"name\":\"legacy-app\",\"bs-dependencies\":[\"reason-react\"]}",
                    StandardCharsets.UTF_8);

            VirtualFile legacyVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(legacyConfigPath);
            assertNotNull(legacyVf);

            BsConfig legacyConfig = BsConfigReader.read(legacyVf);
            assertContainsElements(legacyConfig.getDependencies(), "reason-react");
            assertSize(1, legacyConfig.getDependencies());
            assertFalse(legacyConfig.getDependencies().contains(ORConstants.RESCRIPT_RUNTIME_DEPENDENCY));
        } finally {
            deleteRecursively(tempRoot);
        }
    }

    @Test
    public void testPerfReadNestedWorkspacePackageWithHoistedRuntime() {
        myFixture.addFileToProject("perfMonorepo/node_modules/@rescript/runtime/package.json", "{}");
        PsiFile configPsi = myFixture.addFileToProject("perfMonorepo/apps/web/packages/ui/rescript.json",
                "{\"name\": \"@acme/ui\", \"dependencies\": [\"@acme/shared\"], \"pinned-dependencies\": [\"@acme/shared\"]}");
        VirtualFile configFile = configPsi.getVirtualFile();

        for (int i = 0; i < 50; i++) {
            BsConfigReader.read(configFile);
        }

        int iterations = 200;
        long totalNs = 0;
        for (int i = 0; i < iterations; i++) {
            long start = System.nanoTime();
            BsConfig config = BsConfigReader.read(configFile);
            totalNs += System.nanoTime() - start;
            assertContainsElements(config.getDependencies(), "@acme/shared", ORConstants.RESCRIPT_RUNTIME_DEPENDENCY);
            assertContainsElements(config.getPinnedDependencies(), "@acme/shared");
        }

        double avgMs = (totalNs / (double) iterations) / 1_000_000.0;
        System.out.printf("PERF BsConfigReader.read() 4-level nested workspace package (N=%d): avg=%.4fms total=%.2fms%n",
                iterations, avgMs, totalNs / 1_000_000.0);
        assertTrue("Average BsConfigReader.read() latency exceeded 5ms: " + avgMs + "ms", avgMs < 5.0);
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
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
