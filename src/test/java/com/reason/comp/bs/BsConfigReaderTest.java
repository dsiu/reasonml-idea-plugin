package com.reason.comp.bs;

import com.reason.ide.ORBasePlatformTestCase;

import java.io.*;
import java.util.*;

import org.jetbrains.annotations.NotNull;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runners.*;

@RunWith(JUnit4.class)
public class BsConfigReaderTest extends ORBasePlatformTestCase {
    @Override
    protected @NotNull String getTestDataPath() {
        return "src/test/testData/com/reason/bs";
    }

    @Test
    public void testName() {
        BsConfig bsConfig = BsConfigReader.parse(toJson("{'name': 'x'}"));
        assertEquals("x", bsConfig.getName());
    }

    @Test
    public void testTrailingComma() {
        BsConfig bsConfig = BsConfigReader.parse(toJson("{'sources': ['a',  ],\n  },"));
        assertContainsElements(bsConfig.getSources(), "a");
    }

    @Test
    public void test_GHIssue214() throws IOException {
        BsConfig bsConf = BsConfigReader.parse(loadFile("issue_214.json"));
        assertNotNull(bsConf);
    }

    @Test
    public void testJsx() {
        BsConfig bsConfig = BsConfigReader.parse(toJson("{'name': 'x', 'reason': {'react-jsx': 2}}"));
        assertEquals("2", bsConfig.getJsxVersion());

        BsConfig bsConfig2 = BsConfigReader.parse(toJson("{'name': 'x', 'reason': true}")); // ?
        assertNull(bsConfig2.getJsxVersion());
    }

    @Test
    public void testNamespace() {
        BsConfig conf1 = BsConfigReader.parse(toJson("{'name': 'x', 'namespace': 'Foo'}"));
        assertTrue(conf1.hasNamespace());
        assertEquals("Foo", conf1.getNamespace());

        BsConfig conf2 = BsConfigReader.parse(toJson("{'name': 'auto', 'namespace': true}"));
        assertTrue(conf2.hasNamespace());
        assertEquals("Auto", conf2.getNamespace());

        assertFalse(BsConfigReader.parse(toJson("{'name': 'x', 'namespace': false}")).hasNamespace());
        assertFalse(BsConfigReader.parse(toJson("{'name': 'x'}")).hasNamespace());
    }

    @Test
    public void testPpx() {
        BsConfig bsConfig = BsConfigReader.parse(toJson("{'name': 'x', 'ppx-flags': ['graphql/ppx', 'other/ppx']}"));
        assertSize(2, bsConfig.getPpx());
        assertEquals("graphql/ppx", bsConfig.getPpx()[0]);
        assertEquals("other/ppx", bsConfig.getPpx()[1]);
    }

    @Test
    public void testJsonWithComment() throws IOException {
        BsConfig bsConf = BsConfigReader.parse(loadFile("comments.json"));
        assertEquals("comments", bsConf.getName());
    }

    @Test
    public void testBsPlatform() throws IOException {
        BsConfig bsConfig = BsConfigReader.parse(loadFile("bsplatform.json"));
        assertEquals("bs-platform", bsConfig.getName());
    }

    @Test
    public void testSourcesAsString() throws IOException {
        BsConfig bsConfig = BsConfigReader.parse(loadFile("src_string.json"));

        Set<String> sources = bsConfig.getSources();
        assertSize(1, sources);
        assertEquals("xxx", sources.iterator().next());
    }

    @Test
    public void testSourcesAsSourceItem() throws IOException {
        BsConfig bsConfig = BsConfigReader.parse(loadFile("src_object.json"));

        Set<String> sources = bsConfig.getSources();
        assertSize(1, sources);
        assertEquals("yyy", sources.iterator().next());
    }

    @Test
    public void testSourcesAsArray() throws IOException {
        BsConfig bsConfig = BsConfigReader.parse(loadFile("src_array.json"));

        Set<String> sources = bsConfig.getSources();
        assertSize(3, sources);
        assertContainsElements(sources, "x", "y", "z");
    }

    @Test
    public void testDepsRead() throws IOException {
        BsConfig bsConfig = BsConfigReader.parse(loadFile("deps.json"));
        assertSize(2, bsConfig.getDependencies());
    }

    // https://github.com/giraud/reasonml-idea-plugin/issues/418
    @Test
    public void testBscFlags() {
        BsConfig bsConfig = BsConfigReader.parse(toJson("{'name': 'x', 'bsc-flags': ['-no-alias-deps', '-open RescriptCore']}"));
        assertSize(2, bsConfig.getBscFlags());
        assertSize(1, bsConfig.getOpenedDeps());
        assertContainsElements(bsConfig.getOpenedDeps(), "RescriptCore");
    }

    @Test
    public void testBsDevDependencies() {
        BsConfig bsConfig = BsConfigReader.parse(toJson("{'name': 'x', 'bs-dependencies': ['a'], 'bs-dev-dependencies': ['b', 'c']}"));
        assertContainsElements(bsConfig.getDependencies(), "a");
        assertSize(1, bsConfig.getDependencies());
        assertContainsElements(bsConfig.getDevDependencies(), "b", "c");
        assertSize(2, bsConfig.getDevDependencies());
    }

    @Test
    public void testV12DependenciesAndCompilerFlags() {
        BsConfig bsConfig = BsConfigReader.parse(
                "{\"name\": \"v12\", \"dependencies\": [\"@rescript/react\", \"rescript-schema\"], " +
                "\"dev-dependencies\": [\"@rescript/test\"], " +
                "\"compiler-flags\": [\"-open RescriptCore\", \"-open\", \"MyPrelude\", \"-w +A\"]}");
        assertContainsElements(bsConfig.getDependencies(), "@rescript/react", "rescript-schema");
        assertSize(2, bsConfig.getDependencies());
        assertContainsElements(bsConfig.getDevDependencies(), "@rescript/test");
        assertSize(1, bsConfig.getDevDependencies());
        assertContainsElements(bsConfig.getBscFlags(), "-open RescriptCore", "-open", "MyPrelude", "-w +A");
        assertContainsElements(bsConfig.getOpenedDeps(), "RescriptCore", "MyPrelude");
        assertSize(2, bsConfig.getOpenedDeps());
    }

    @Test
    public void testV12JsxModuleAndPreserve() {
        BsConfig v12Config = BsConfigReader.parse(
                "{\"name\": \"x\", \"jsx\": {\"version\": 4, \"module\": \"react\", \"preserve\": true}}");
        assertEquals("4", v12Config.getJsxVersion());
        assertNull(v12Config.getJsxMode());
        assertEquals("react", v12Config.getJsxModule());
        assertTrue(v12Config.isJsxPreserve());

        BsConfig v11Config = BsConfigReader.parse(
                "{\"name\": \"x\", \"jsx\": {\"version\": 4, \"mode\": \"automatic\"}}");
        assertEquals("4", v11Config.getJsxVersion());
        assertEquals("automatic", v11Config.getJsxMode());
        assertNull(v11Config.getJsxModule());
        assertFalse(v11Config.isJsxPreserve());
    }

    @Test
    public void testWarningsExperimentalSuffixAndExternalStdlib() {
        BsConfig bsConfig = BsConfigReader.parse(
                "{\"name\": \"v12\", \"suffix\": \".res.mjs\", \"external-stdlib\": \"@rescript/std\", " +
                "\"warnings\": {\"number\": \"+A-42-48\", \"error\": \"+101\"}, " +
                "\"experimental-features\": {\"LetUnwrap\": true}}");
        assertEquals(".res.mjs", bsConfig.getSuffix());
        assertEquals("@rescript/std", bsConfig.getExternalStdlib());
        assertEquals("+A-42-48", bsConfig.getWarningsNumber());
        assertEquals("+101", bsConfig.getWarningsError());
        assertTrue(bsConfig.isLetUnwrapEnabled());
        assertTrue(bsConfig.isExperimentalFeatureEnabled("LetUnwrap"));
        assertFalse(bsConfig.isExperimentalFeatureEnabled("Unknown"));

        BsConfig boolErrorConfig = BsConfigReader.parse(
                "{\"name\": \"v12\", \"warnings\": {\"number\": \"+A\", \"error\": true}, " +
                "\"experimental-features\": {\"LetUnwrap\": false}}");
        assertEquals("+A", boolErrorConfig.getWarningsNumber());
        assertEquals("true", boolErrorConfig.getWarningsError());
        assertFalse(boolErrorConfig.isLetUnwrapEnabled());
    }

    @Test
    public void testMalformedV12FieldsDoNotThrow() {
        BsConfig bsConfig = BsConfigReader.parse(toJson(
                "{'name': 'x', 'jsx': true, 'dependencies': {}, 'warnings': 'invalid', 'experimental-features': []}"));
        assertEquals("x", bsConfig.getName());
        assertNull(bsConfig.getJsxVersion());
        assertFalse(bsConfig.isJsxPreserve());
        assertEmpty(bsConfig.getDependencies());
        assertNull(bsConfig.getWarningsNumber());
        assertNull(bsConfig.getWarningsError());
        assertFalse(bsConfig.isLetUnwrapEnabled());
    }

    @Test
    public void testOpenFlagEdgeCases() {
        assertEmpty(BsConfigReader.parse("{\"name\": \"x\", \"compiler-flags\": [\"-open\", \"-w +A\"]}").getOpenedDeps());
        assertEmpty(BsConfigReader.parse("{\"name\": \"x\", \"compiler-flags\": [\"-open\", \"   \"]}").getOpenedDeps());
        assertEmpty(BsConfigReader.parse("{\"name\": \"x\", \"compiler-flags\": [\"-open\"]}").getOpenedDeps());
        assertEmpty(BsConfigReader.parse("{\"name\": \"x\", \"compiler-flags\": [\"-open   \"]}").getOpenedDeps());

        BsConfig validConfig = BsConfigReader.parse(
                "{\"name\": \"x\", \"compiler-flags\": [\"-w +A\", \"-open\", \"RealMod\", \"-open   \"]}");
        assertSize(1, validConfig.getOpenedDeps());
        assertContainsElements(validConfig.getOpenedDeps(), "RealMod");
    }

    @Test
    public void testAddDependencyIgnoresEmptyString() {
        BsConfig bsConfig = BsConfigReader.parse("{\"name\": \"x\", \"dependencies\": [\"a\"]}");
        bsConfig.addDependency("");
        assertSize(1, bsConfig.getDependencies());
        assertContainsElements(bsConfig.getDependencies(), "a");
        assertFalse(bsConfig.getDependencies().contains(""));

        bsConfig.addDependency("b");
        assertSize(2, bsConfig.getDependencies());
        assertContainsElements(bsConfig.getDependencies(), "a", "b");
    }

    @Test
    public void testNormalizeTrailingCommasPreservesStringsAndComments() {
        String json = "{\n" +
                "  // line comment with , } and , ]\n" +
                "  \"name\": \"a \\\"quoted\\\", ] , } value\",\n" +
                "  /* block comment with , } and , ] */\n" +
                "  \"sources\": [\"src\", ],\n" +
                "  \"dependencies\": [\"dep-a\", ],\n" +
                "},";
        BsConfig bsConfig = BsConfigReader.parse(json);
        assertEquals("a \"quoted\", ] , } value", bsConfig.getName());
        assertContainsElements(bsConfig.getSources(), "src");
        assertContainsElements(bsConfig.getDependencies(), "dep-a");
    }

    @Test
    public void testLegacyAndV12KeysMergeAdditively() {
        String json = "{" +
                "\"name\": \"merged\"," +
                "\"bs-dependencies\": [\"legacy-dep\"]," +
                "\"dependencies\": [\"v12-dep\"]," +
                "\"bs-dev-dependencies\": [\"legacy-dev\"]," +
                "\"dev-dependencies\": [\"v12-dev\"]," +
                "\"bsc-flags\": [\"-open LegacyOpen\"]," +
                "\"compiler-flags\": [\"-open V12Open\", \"-w +A\"]" +
                "}";
        BsConfig bsConfig = BsConfigReader.parse(json);
        assertSize(2, bsConfig.getDependencies());
        assertContainsElements(bsConfig.getDependencies(), "legacy-dep", "v12-dep");
        assertSize(2, bsConfig.getDevDependencies());
        assertContainsElements(bsConfig.getDevDependencies(), "legacy-dev", "v12-dev");
        assertSize(3, bsConfig.getBscFlags());
        assertContainsElements(bsConfig.getBscFlags(), "-open LegacyOpen", "-open V12Open", "-w +A");
        assertSize(2, bsConfig.getOpenedDeps());
        assertContainsElements(bsConfig.getOpenedDeps(), "LegacyOpen", "V12Open");
    }

    @Test
    public void testMalformedNestedFieldValues() {
        BsConfig bsConfig = BsConfigReader.parse(
                "{\"name\": \"x\", \"namespace\": {}, " +
                "\"experimental-features\": {\"LetUnwrap\": \"yes\", \"Num\": 1, \"Flag\": true}, " +
                "\"warnings\": {\"error\": false}, " +
                "\"dependencies\": [\"ok\", \"\", 42, null]}");
        assertFalse(bsConfig.hasNamespace());
        assertEquals("", bsConfig.getNamespace());
        assertEquals(Map.of("Flag", true), bsConfig.getExperimentalFeatures());
        assertFalse(bsConfig.isLetUnwrapEnabled());
        assertTrue(bsConfig.isExperimentalFeatureEnabled("Flag"));
        assertEquals("false", bsConfig.getWarningsError());
        assertSize(1, bsConfig.getDependencies());
        assertContainsElements(bsConfig.getDependencies(), "ok");

        BsConfig numericErrorConfig = BsConfigReader.parse("{\"name\": \"x\", \"warnings\": {\"error\": 123}}");
        assertNull(numericErrorConfig.getWarningsError());
    }
}
