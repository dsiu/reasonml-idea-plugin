package com.reason.ide;

import com.intellij.application.options.*;
import com.intellij.codeInsight.daemon.impl.*;
import com.intellij.execution.filters.*;
import com.intellij.execution.process.*;
import com.intellij.lang.annotation.*;
import com.intellij.lang.javascript.library.*;
import com.intellij.openapi.command.*;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.impl.*;
import com.intellij.psi.*;
import com.intellij.psi.util.*;
import com.intellij.testFramework.*;
import com.intellij.util.indexing.*;
import com.intellij.webcore.libraries.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.comp.rescript.*;
import com.reason.ide.annotations.*;
import com.reason.ide.console.*;
import com.reason.ide.console.rescript.*;
import com.reason.ide.format.*;
import com.reason.ide.js.*;
import com.reason.ide.search.index.*;
import kotlin.*;
import kotlin.coroutines.*;
import org.jetbrains.annotations.*;
import org.junit.*;

import javax.swing.*;
import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.stream.*;

/**
 * Headless real-IntelliJ end-to-end integration test covering PR-1 through PR-10
 * against IntelliJ's real PSI/highlighting/completion/navigation/config/icon services
 * and a real ReScript v12.3.1 installation (when available via RESCRIPT_V12_PROTO).
 */
@SuppressWarnings("ConstantConditions")
public class RescriptV12EndToEndIdeTest extends ORBasePlatformTestCase {
    @Override
    protected @NotNull String getTestDataPath() {
        return "src/test/testData/com/reason/lang";
    }

    private static @Nullable Path resolveRealRescriptProtoDir() {
        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        if (platformPkg == null) {
            return null;
        }
        String envPath = System.getProperty("rescript.v12.proto.dir");
        if (envPath == null || envPath.isBlank()) {
            envPath = System.getenv("RESCRIPT_V12_PROTO");
        }
        if (envPath != null && !envPath.isBlank()) {
            Path candidate = Paths.get(envPath);
            Path rescriptExe = candidate.resolve("node_modules").resolve(platformPkg).resolve("bin").resolve("rescript.exe");
            if (Files.isRegularFile(rescriptExe)) {
                return candidate;
            }
        }
        String binPath = System.getProperty("rescript.v12.bin.dir");
        if (binPath == null || binPath.isBlank()) {
            binPath = System.getenv("RESCRIPT_V12_BIN");
        }
        if (binPath != null && !binPath.isBlank()) {
            Path binDir = Paths.get(binPath).toAbsolutePath();
            Path pkgDir = binDir.getParent();
            Path scopeDir = pkgDir != null ? pkgDir.getParent() : null;
            Path nodeModules = scopeDir != null ? scopeDir.getParent() : null;
            Path protoDir = nodeModules != null ? nodeModules.getParent() : null;
            if (protoDir != null && Files.isRegularFile(protoDir.resolve("node_modules").resolve(platformPkg).resolve("bin").resolve("rescript.exe"))) {
                return protoDir;
            }
        }
        return null;
    }

    private static void safeDeleteTempProject(@NotNull Path tempDir) {
        if (!Files.exists(tempDir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(tempDir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static void assertNoHighlightErrors(@NotNull List<HighlightInfo> highlights) {
        List<HighlightInfo> errors = highlights.stream()
                .filter(h -> h.getSeverity() == HighlightSeverity.ERROR)
                .toList();
        assertTrue(
                "Expected zero HighlightSeverity.ERROR diagnostics, got: " + errors,
                errors.isEmpty());
    }

    private static void assertNoPsiErrors(@NotNull PsiFile psiFile) {
        Collection<PsiErrorElement> errors = PsiTreeUtil.findChildrenOfType(psiFile, PsiErrorElement.class);
        assertTrue(
                "Expected zero PsiErrorElement nodes in " + psiFile.getName() + ", got: "
                        + errors.stream().map(e -> e.getErrorDescription() + " at '" + e.getText() + "'").toList(),
                errors.isEmpty());
    }

    private static void assertHyperlinkLocation(
            @NotNull OpenFileHyperlinkInfo link,
            @NotNull VirtualFile expectedFile,
            int expectedZeroBasedLine,
            int expectedZeroBasedColumn) {
        OpenFileDescriptor descriptor = link.getDescriptor();
        assertNotNull("OpenFileHyperlinkInfo should have a descriptor", descriptor);
        assertEquals(expectedFile, descriptor.getFile());
        int actualLine;
        int actualColumn;
        if (descriptor.getLine() >= 0) {
            actualLine = descriptor.getLine();
            actualColumn = descriptor.getColumn();
        } else {
            int offset = descriptor.getOffset();
            assertTrue("Expected valid offset in OpenFileDescriptor, got: " + offset, offset >= 0);
            Document doc = FileDocumentManager.getInstance().getDocument(expectedFile);
            assertNotNull("Document should be available for " + expectedFile.getName(), doc);
            actualLine = doc.getLineNumber(offset);
            actualColumn = offset - doc.getLineStartOffset(actualLine);
        }
        assertEquals("0-based line for " + expectedFile.getName(), expectedZeroBasedLine, actualLine);
        assertEquals("0-based column for " + expectedFile.getName(), expectedZeroBasedColumn, actualColumn);
    }

    // -------------------------------------------------------------------------
    // PR-1: rescript.json v12 schema, ORCompilerConfigManager, JsIconProvider
    // -------------------------------------------------------------------------

    @Test
    public void test_pr1_rescript_json_config_manager_and_js_icons() {
        String rescriptJson = """
                {
                  "name": "v12-e2e-app",
                  "sources": [
                    { "dir": "src", "subdirs": true },
                    { "dir": "test", "type": "dev" }
                  ],
                  "dependencies": ["@rescript/core", "@rescript/react"],
                  "dev-dependencies": ["rescript-vitest"],
                  "compiler-flags": ["-open", "RescriptCore", "-w", "+A-42"],
                  "jsx": {
                    "version": 4,
                    "mode": "automatic",
                    "preserve": true,
                    "module": "react"
                  },
                  "experimental-features": {
                    "LetUnwrap": true
                  },
                  "warnings": {
                    "number": "+A-42-48",
                    "error": "+101"
                  },
                  "suffix": ".res.mjs",
                  "external-stdlib": "@rescript/runtime"
                }
                """;

        VirtualFile configVf = myFixture.addFileToProject("rescript.json", rescriptJson).getVirtualFile();
        PsiFile srcFile = myFixture.addFileToProject("src/App.res", "let x = 1\n");

        ORCompilerConfigManager configManager = getProject().getService(ORCompilerConfigManager.class);
        BsConfig config = configManager.getConfig(configVf);
        assertNotNull("ORCompilerConfigManager.getConfig() should parse v12 rescript.json", config);

        assertEquals("v12-e2e-app", config.getName());
        assertContainsElements(config.getDependencies(), "@rescript/core", "@rescript/react");
        assertContainsElements(config.getDevDependencies(), "rescript-vitest");
        assertContainsElements(config.getBscFlags(), "-open", "RescriptCore", "-w", "+A-42");
        assertContainsElements(config.getOpenedDeps(), "RescriptCore");
        assertEquals("4", config.getJsxVersion());
        assertEquals("automatic", config.getJsxMode());
        assertEquals("react", config.getJsxModule());
        assertTrue(config.isJsxPreserve());
        assertTrue(config.isUncurried());
        assertTrue(config.isLetUnwrapEnabled());
        assertTrue(config.isExperimentalFeatureEnabled("LetUnwrap"));
        assertEquals("+A-42-48", config.getWarningsNumber());
        assertEquals("+101", config.getWarningsError());
        assertEquals(".res.mjs", config.getSuffix());
        assertEquals("@rescript/runtime", config.getExternalStdlib());

        BsConfig nearest = configManager.getNearestConfig(srcFile);
        assertSame("getNearestConfig should return the same cached BsConfig", config, nearest);

        // JsIconProvider on .res.mjs, .bs.js, .res.js, .res.cjs vs plain .js
        PsiFile resMjs = myFixture.addFileToProject("src/App.res.mjs", "export const x = 1;\n");
        PsiFile bsJs = myFixture.addFileToProject("src/Legacy.bs.js", "export const y = 2;\n");
        PsiFile resJs = myFixture.addFileToProject("src/Mod.res.js", "export const z = 3;\n");
        PsiFile resCjs = myFixture.addFileToProject("src/Common.res.cjs", "exports.w = 4;\n");
        PsiFile plainJs = myFixture.addFileToProject("src/Plain.js", "export const p = 5;\n");

        JsIconProvider iconProvider = new JsIconProvider();
        Icon resMjsIcon = iconProvider.getIcon(resMjs, 0);
        Icon bsJsIcon = iconProvider.getIcon(bsJs, 0);
        Icon resJsIcon = iconProvider.getIcon(resJs, 0);
        Icon resCjsIcon = iconProvider.getIcon(resCjs, 0);
        Icon plainJsIcon = iconProvider.getIcon(plainJs, 0);

        assertEquals(ORIcons.BS_FILE, resMjsIcon);
        assertEquals(ORIcons.BS_FILE, bsJsIcon);
        assertEquals(ORIcons.BS_FILE, resJsIcon);
        assertEquals(ORIcons.BS_FILE, resCjsIcon);
        assertNull("Plain .js files should not receive ReScript JS icon", plainJsIcon);
    }

    // -------------------------------------------------------------------------
    // PR-2: Real rescript@12.3.1 binary discovery, -V version, stdin formatting
    // -------------------------------------------------------------------------

    @Test
    public void test_pr2_real_v12_binary_discovery_version_and_formatting() throws IOException {
        Path protoDir = resolveRealRescriptProtoDir();
        Assume.assumeTrue("Skipping external-binary test: rescript@12.3.1 not found", protoDir != null);

        Path tempDir = Files.createTempDirectory("rescript-v12-e2e-pr2").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString(), protoDir.toRealPath().toString());
        try {
            Files.createSymbolicLink(tempDir.resolve("node_modules"), protoDir.resolve("node_modules"));
            Files.createDirectories(tempDir.resolve("src"));
            Files.writeString(tempDir.resolve("rescript.json"), """
                    {
                      "name": "e2e-pr2",
                      "sources": [{ "dir": "src", "subdirs": true }],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs",
                      "jsx": { "version": 4 }
                    }
                    """, StandardCharsets.UTF_8);

            String unformatted = "let   x=1+2\nlet   add=(a,b)=>a+b\n";
            Path srcPath = Files.writeString(tempDir.resolve("src/Fmt.res"), unformatted, StandardCharsets.UTF_8);

            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);

            VirtualFile srcVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(srcPath);
            assertNotNull(srcVf);

            // Binary discovery
            VirtualFile rescriptBin = ResPlatform.findRescriptExecutable(getProject(), srcVf);
            assertNotNull("ResPlatform.findRescriptExecutable should find v12 native binary", rescriptBin);
            assertTrue("Expected rescript.exe, got: " + rescriptBin.getPath(), rescriptBin.getName().equals("rescript.exe"));

            VirtualFile bscBin = ResPlatform.findBscExecutable(getProject(), srcVf);
            assertNotNull("ResPlatform.findBscExecutable should find v12 bsc binary", bscBin);
            assertTrue("Expected bsc.exe, got: " + bscBin.getPath(), bscBin.getName().equals("bsc.exe"));

            // Version detection via -V
            ResCompiler compiler = getProject().getService(ResCompiler.class);
            String fullVersion = compiler.getFullVersion(srcVf);
            assertEquals("rescript 12.3.1", fullVersion);

            // Formatting via ResFormatProcess
            ResFormatProcess formatProcess = getProject().getService(ResFormatProcess.class);
            String formatted = formatProcess.format(srcVf, false, unformatted);
            assertEquals("let x = 1 + 2\nlet add = (a, b) => a + b\n", formatted);

            // Formatting via IntelliJ's ORPostFormatProcessor on real PsiFile
            PsiFile psiFile = PsiManager.getInstance(getProject()).findFile(srcVf);
            assertNotNull(psiFile);
            PsiElement processed = new ORPostFormatProcessor().processElement(psiFile, CodeStyle.getSettings(psiFile));
            assertEquals("let x = 1 + 2\nlet add = (a, b) => a + b\n", processed.getText());
        } finally {
            safeDeleteTempProject(tempDir);
        }
    }

    // -------------------------------------------------------------------------
    // PR-3: Real rescript build + ResErrorAnnotator + RescriptConsoleFilter
    // -------------------------------------------------------------------------

    @Test
    public void test_pr3_real_v12_build_annotator_and_console_filter() throws Exception {
        Path protoDir = resolveRealRescriptProtoDir();
        Assume.assumeTrue("Skipping external-binary test: rescript@12.3.1 not found", protoDir != null);

        Path tempDir = Files.createTempDirectory("rescript-v12-e2e-pr3").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString(), protoDir.toRealPath().toString());
        try {
            Files.createSymbolicLink(tempDir.resolve("node_modules"), protoDir.resolve("node_modules"));
            Files.createDirectories(tempDir.resolve("src"));
            Files.writeString(tempDir.resolve("rescript.json"), """
                    {
                      "name": "e2e-pr3",
                      "sources": [{ "dir": "src", "subdirs": true }],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs",
                      "jsx": { "version": 4 }
                    }
                    """, StandardCharsets.UTF_8);

            Path validPath = Files.writeString(
                    tempDir.resolve("src/Valid.res"),
                    "let answer: int = 42\n",
                    StandardCharsets.UTF_8);
            Path warnPath = Files.writeString(
                    tempDir.resolve("src/UnusedWarn.res"),
                    "let compute = () => {\n  let unusedVar = 123\n  42\n}\n",
                    StandardCharsets.UTF_8);

            String platformPkg = ORPlatform.getRescriptPlatformPackage();
            assertNotNull(platformPkg);
            Path rescriptExe = tempDir.resolve("node_modules").resolve(platformPkg).resolve("bin").resolve("rescript.exe");

            // Initial build with valid + warning modules -> succeeds and writes lib/bs/compiler-info.json
            ProcessBuilder initialPb = new ProcessBuilder(rescriptExe.toString(), "build");
            initialPb.directory(tempDir.toFile());
            initialPb.redirectErrorStream(true);
            Process initialProc = initialPb.start();
            String initialBuildOutput = new String(initialProc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue("initial rescript build timed out", initialProc.waitFor(30, TimeUnit.SECONDS));
            assertEquals("Initial build should succeed. Output:\n" + initialBuildOutput, 0, initialProc.exitValue());

            // Verify lib/bs/compiler-info.json was produced by v12 build
            assertTrue(
                    "Expected lib/bs/compiler-info.json after v12 build. Build output:\n" + initialBuildOutput,
                    Files.isRegularFile(tempDir.resolve("lib/bs/compiler-info.json")));

            // Add a type-error module and run real `rescript build` again
            Path errPath = Files.writeString(
                    tempDir.resolve("src/TypeErr.res"),
                    "let bad: int = \"not_an_int\"\n",
                    StandardCharsets.UTF_8);

            ProcessBuilder errPb = new ProcessBuilder(rescriptExe.toString(), "build");
            errPb.directory(tempDir.toFile());
            errPb.redirectErrorStream(true);
            Process buildProc = errPb.start();
            String errBuildOutput = new String(buildProc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertTrue("rescript build timed out", buildProc.waitFor(30, TimeUnit.SECONDS));
            Assert.assertNotEquals("Expected non-zero exit code due to TypeErr.res", 0, buildProc.exitValue());

            String combinedBuildOutput = initialBuildOutput + "\n" + errBuildOutput;

            // Refresh VFS
            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);

            VirtualFile validVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(validPath);
            VirtualFile warnVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(warnPath);
            VirtualFile errVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(errPath);
            assertNotNull(validVf);
            assertNotNull(warnVf);
            assertNotNull(errVf);

            // Resolve compiler via real ORCompilerManager
            ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
            ORResolvedCompiler<?> resolved = compilerManager.getCompiler(validVf);
            assertNotNull("ORCompilerManager.getCompiler should resolve v12 ResResolvedCompiler", resolved);
            assertInstanceOf(resolved, ResResolvedCompiler.class);
            ResResolvedCompiler resCompiler = (ResResolvedCompiler) resolved;

            // 1. Valid module -> 0 diagnostics
            myFixture.openFileInEditor(validVf);
            PsiFile validPsi = PsiManager.getInstance(getProject()).findFile(validVf);
            assertNotNull(validPsi);
            ORErrorAnnotator.InitialInfo<ResResolvedCompiler> validInit =
                    ResErrorAnnotator.collectInformation(resCompiler, myFixture.getEditor(), validPsi);
            assertNotNull("collectInformation should succeed for Valid.res", validInit);
            ORErrorAnnotator.AnnotationResult validResult = ResErrorAnnotator.doAnnotate(validInit);
            assertNotNull(validResult);
            assertEmpty("Valid.res should have zero compiler diagnostics", validResult.outputInfo());

            // 2. Type-error module -> 1 error diagnostic with exact line/col
            myFixture.openFileInEditor(errVf);
            PsiFile errPsi = PsiManager.getInstance(getProject()).findFile(errVf);
            assertNotNull(errPsi);
            ORErrorAnnotator.InitialInfo<ResResolvedCompiler> errInit =
                    ResErrorAnnotator.collectInformation(resCompiler, myFixture.getEditor(), errPsi);
            assertNotNull("collectInformation should succeed for TypeErr.res", errInit);
            ORErrorAnnotator.AnnotationResult errResult = ResErrorAnnotator.doAnnotate(errInit);
            assertNotNull(errResult);
            assertSize(1, errResult.outputInfo());
            OutputInfo errInfo = errResult.outputInfo().getFirst();
            assertTrue("TypeErr.res diagnostic should be an error", errInfo.isError);
            assertEquals(1, errInfo.lineStart);
            assertEquals(16, errInfo.colStart);
            assertEquals(27, errInfo.colEnd);
            assertTrue("Unexpected error message: " + errInfo.message, errInfo.message.contains("string"));

            // 3. Unused-variable warning module -> 1 warning diagnostic with exact line/col
            myFixture.openFileInEditor(warnVf);
            PsiFile warnPsi = PsiManager.getInstance(getProject()).findFile(warnVf);
            assertNotNull(warnPsi);
            ORErrorAnnotator.InitialInfo<ResResolvedCompiler> warnInit =
                    ResErrorAnnotator.collectInformation(resCompiler, myFixture.getEditor(), warnPsi);
            assertNotNull("collectInformation should succeed for UnusedWarn.res", warnInit);
            ORErrorAnnotator.AnnotationResult warnResult = ResErrorAnnotator.doAnnotate(warnInit);
            assertNotNull(warnResult);
            assertSize(1, warnResult.outputInfo());
            OutputInfo warnInfo = warnResult.outputInfo().getFirst();
            assertFalse("UnusedWarn.res diagnostic should be a warning (isError == false)", warnInfo.isError);
            assertEquals(2, warnInfo.lineStart);
            assertEquals(7, warnInfo.colStart);
            assertEquals(15, warnInfo.colEnd);
            assertTrue("Unexpected warning message: " + warnInfo.message, warnInfo.message.contains("unusedVar"));

            // 4. RescriptConsoleFilter on real `rescript build` output (ANSI-decoded like ConsoleViewImpl) -> clickable OpenFileHyperlinkInfo
            AnsiEscapeDecoder ansiDecoder = new AnsiEscapeDecoder();
            StringBuilder plainBuildOutput = new StringBuilder();
            ansiDecoder.escapeText(combinedBuildOutput, ProcessOutputTypes.STDOUT, (chunk, attributes) -> plainBuildOutput.append(chunk));

            RescriptConsoleFilter consoleFilter = new RescriptConsoleFilter(getProject());
            List<OpenFileHyperlinkInfo> errLinks = new ArrayList<>();
            List<OpenFileHyperlinkInfo> warnLinks = new ArrayList<>();
            int offset = 0;
            for (String rawLine : plainBuildOutput.toString().split("\n")) {
                String lineWithNewline = rawLine + "\n";
                offset += lineWithNewline.length();
                Filter.Result filterResult = consoleFilter.applyFilter(lineWithNewline, offset);
                if (filterResult != null) {
                    for (Filter.ResultItem item : filterResult.getResultItems()) {
                        if (item.getHyperlinkInfo() instanceof OpenFileHyperlinkInfo openLink) {
                            OpenFileDescriptor descriptor = openLink.getDescriptor();
                            if (descriptor != null) {
                                if (errVf.equals(descriptor.getFile())) {
                                    errLinks.add(openLink);
                                } else if (warnVf.equals(descriptor.getFile())) {
                                    warnLinks.add(openLink);
                                }
                            }
                        }
                    }
                }
            }

            assertFalse(
                    "RescriptConsoleFilter should produce OpenFileHyperlinkInfo for TypeErr.res from real build output:\n" + plainBuildOutput,
                    errLinks.isEmpty());
            assertHyperlinkLocation(errLinks.getFirst(), errVf, 0, 15);

            assertFalse(
                    "RescriptConsoleFilter should produce OpenFileHyperlinkInfo for UnusedWarn.res from real build output:\n" + plainBuildOutput,
                    warnLinks.isEmpty());
            assertHyperlinkLocation(warnLinks.getFirst(), warnVf, 1, 6);
        } finally {
            safeDeleteTempProject(tempDir);
        }
    }

    // -------------------------------------------------------------------------
    // PR-5 through PR-10: All v11/v12 syntax together -> zero highlight errors
    // -------------------------------------------------------------------------

    @Test
    public void test_pr5_to_pr10_v12_syntax_highlighting_zero_errors() {
        myFixture.addFileToProject("rescript.json", """
                {
                  "name": "v12-syntax-e2e",
                  "jsx": { "version": 4, "preserve": true },
                  "experimental-features": { "LetUnwrap": true }
                }
                """);

        String v12Code = """
                "use server"

                // PR-5: Operators, regex, polyvariants, bigint, tagged template
                let power = 2.0 ** 8.0
                let bits = (~~~1 ||| 2 &&& 3 ^^^ 4) << 1 >> 1 >>> 1
                let re = /a\\/b/gi
                let polyStr = #"foo-bar"
                let polyInt = #123
                let big = 123n
                let a = 10
                let query = sql`x=${a + 1}`

                // PR-6: async/await, optional record fields, exotic identifiers, templates
                type opts = {a?: int, b: string}
                let opt = Some(1)
                let recVal = {a: ?opt, b: `hello ${"world"}`}
                let \\"foo-bar" = 1
                let fetchData = async () => {
                  let v = await Promise.resolve(42)
                  v
                }

                // PR-7: Record/array/variant/pattern spreads, subtype coercion, external inline records
                type baseRec = {a: int, b: string}
                let baseVal = {a: 1, b: "ok"}
                let updatedRec = {...baseVal, a: 2}
                let arr1 = [1, 2, 3]
                let arr2 = [...arr1, 4]
                type baseVariant = | A | B(int)
                type extVariant = | ...baseVariant | C(string)
                let firstOrZero = arr =>
                  switch arr {
                  | [head, ...rest] => head
                  | [] => 0
                  }
                let coerced = (baseVal :> {a: int, b: string})
                external makeObj: {a: int, b?: string} => {c: float} = "makeObj"

                // PR-8: Dict literals and dict pattern matching
                let name = "alice"
                let userDict = dict{"name": name, "role": "admin"}
                let extractName = d =>
                  switch d {
                  | dict{"name": n} => n
                  | _ => "unknown"
                  }

                // PR-9: @jsx.component, generic JSX, hyphenated custom elements
                module Comp = {
                  @jsx.component
                  let make = (~x: int) => <div />
                }
                @jsx.component
                let make = (~title: string) => {
                  <div>
                    <Comp<int> x=1 />
                    <custom-element data-id="1" />
                  </div>
                }

                // PR-10: let?, directives, %todo, dynamic import, import attributes, @unboxed/@tag
                @module("./data.json", {with: {type: "json"}})
                external jsonData: JSON.t = "default"

                @unboxed
                type unboxedVal =
                  | Str(string)
                  | Num(int)

                @tag("kind")
                type taggedVal =
                  | First({x: int})
                  | Second({y: string})

                let loadDynamic = async () => {
                  let fn = await import(Comp.make)
                  fn
                }

                let unwrapDemo = (getOpt, getPair) => {
                  let? x = getOpt()
                  let? (p, q) = getPair(x)
                  Some(p + q)
                }

                let notYet = %todo
                let notYetWithMsg = %todo("implement later")
                """;

        PsiFile file = myFixture.configureByText("V12AllFeatures.res", v12Code);
        assertNoPsiErrors(file);
        assertNoHighlightErrors(myFixture.doHighlighting());
    }

    // -------------------------------------------------------------------------
    // PR-9 & PR-10: @jsx.component completion + Go to Declaration
    // -------------------------------------------------------------------------

    @Test
    public void test_pr9_jsx_component_completion_and_goto_declaration() {
        myFixture.configureByFiles("pervasives.ml");
        myFixture.addFileToProject("rescript.json", """
                {
                  "name": "v12-completion-e2e",
                  "jsx": { "version": 4 }
                }
                """);
        myFixture.addFileToProject("Card.res", """
                @jsx.component
                let make = (~title: string, ~onClose=?) => <div />
                """);
        myFixture.addFileToProject("GenericComp.res", """
                @jsx.component
                let make = (~value: 'a, ~label=?) => <div />
                """);

        // 1. @jsx.component prop completion
        myFixture.configureByText("UseCard.res", "let _ = <Card <caret> />");
        myFixture.completeBasic();
        List<String> cardCompletions = myFixture.getLookupElementStrings();
        assertNotNull(cardCompletions);
        assertContainsElements(cardCompletions, "key", "ref", "title", "onClose");

        // 2. Generic JSX <GenericComp<int> ... /> prop completion
        myFixture.configureByText("UseGeneric.res", "let _ = <GenericComp<int> <caret> />");
        myFixture.completeBasic();
        List<String> genericCompletions = myFixture.getLookupElementStrings();
        assertNotNull(genericCompletions);
        assertContainsElements(genericCompletions, "key", "ref", "value", "label");

        // 3. Go to Declaration resolves standard bound variable
        myFixture.configureByText("NavStandard.res", """
                let targetValue = 42
                let computed = targetValue<caret> + 1
                """);
        PsiElement resolvedStd = getNavigationElementAtCaret();
        assertNotNull("Go to Declaration should resolve standard let binding", resolvedStd);
        assertEquals("targetValue", ((PsiNamedElement) resolvedStd).getName());

        // 4. Go to Declaration resolves let? unwrapped variable
        myFixture.configureByText("NavLetUnwrap.res", """
                let run = getOpt => {
                  let? unwrapped = getOpt()
                  Some(unwrapped<caret>)
                }
                """);
        PsiElement resolvedUnwrap = getNavigationElementAtCaret();
        assertNotNull("Go to Declaration should resolve let? bound variable", resolvedUnwrap);
        assertEquals("unwrapped", ((PsiNamedElement) resolvedUnwrap).getName());
    }

    // -------------------------------------------------------------------------
    // PR-1 (monorepo plan): Real v12 clean + build with null ConsoleView + immediate annotator
    // -------------------------------------------------------------------------

    @Test
    public void test_real_v12_clean_and_build_without_console_view_and_immediate_annotator() throws Exception {
        Path protoDir = resolveRealRescriptProtoDir();
        Assume.assumeTrue("Skipping external-binary test: rescript@12.3.1 not found", protoDir != null);

        Path tempDir = Files.createTempDirectory("rescript-v12-e2e-clean-build").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString(), protoDir.toRealPath().toString());
        try {
            Files.createSymbolicLink(tempDir.resolve("node_modules"), protoDir.resolve("node_modules"));
            Files.createDirectories(tempDir.resolve("src"));
            Files.writeString(tempDir.resolve("rescript.json"), """
                    {
                      "name": "e2e-clean-build",
                      "sources": [{ "dir": "src", "subdirs": true }],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs",
                      "jsx": { "version": 4 }
                    }
                    """, StandardCharsets.UTF_8);

            Path goodPath = Files.writeString(tempDir.resolve("src/Good.res"), "let answer: int = 42\n", StandardCharsets.UTF_8);

            VirtualFile rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            VirtualFile goodVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(goodPath);
            assertNotNull(goodVf);

            assertNull(
                    "ConsoleView should be null when Rescript tool window has never been opened",
                    getProject().getService(ORToolWindowManager.class).getConsoleView(RescriptToolWindowFactory.ID));

            ResCompiler compiler = getProject().getService(ResCompiler.class);

            AtomicBoolean initialBuildDone = new AtomicBoolean(false);
            compiler.run(goodVf, CliType.Rescript.MAKE, _void -> initialBuildDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for initial rescript build", initialBuildDone::get, 30);
            assertTrue("Initial build should produce lib/bs/compiler-info.json", Files.isRegularFile(tempDir.resolve("lib/bs/compiler-info.json")));
            assertTrue("Initial build should produce src/Good.res.mjs", Files.isRegularFile(tempDir.resolve("src/Good.res.mjs")));
            assertNotNull(rootVf.findFileByRelativePath("lib/bs/compiler-info.json"));

            AtomicBoolean cleanDone = new AtomicBoolean(false);
            AtomicBoolean availableAfterClean = new AtomicBoolean(false);
            compiler.run(goodVf, CliType.Rescript.CLEAN, _void -> {
                availableAfterClean.set(compiler.isAvailable());
                cleanDone.set(true);
            });
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for real rescript clean", cleanDone::get, 30);

            assertTrue("compiler.isAvailable() should be true inside clean termination callback", availableAfterClean.get());
            assertFalse("rescript clean should remove lib/bs/compiler-info.json on disk", Files.exists(tempDir.resolve("lib/bs/compiler-info.json")));
            assertFalse("rescript clean should remove src/Good.res.mjs on disk", Files.exists(tempDir.resolve("src/Good.res.mjs")));
            assertNull("VFS should reflect lib/bs artifact removal immediately after clean", rootVf.findFileByRelativePath("lib/bs/compiler-info.json"));

            AtomicBoolean buildDone = new AtomicBoolean(false);
            AtomicBoolean availableAfterBuild = new AtomicBoolean(false);
            compiler.run(goodVf, CliType.Rescript.MAKE, _void -> {
                availableAfterBuild.set(compiler.isAvailable());
                buildDone.set(true);
            });
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for real rescript build", buildDone::get, 30);

            assertTrue("compiler.isAvailable() should be true inside build termination callback", availableAfterBuild.get());
            assertTrue("rescript build should produce lib/bs/compiler-info.json", Files.isRegularFile(tempDir.resolve("lib/bs/compiler-info.json")));
            assertTrue("rescript build should produce src/Good.res.mjs", Files.isRegularFile(tempDir.resolve("src/Good.res.mjs")));
            assertNotNull(
                    "VFS should see lib/bs/compiler-info.json immediately after build without manual refresh",
                    rootVf.findFileByRelativePath("lib/bs/compiler-info.json"));

            Path errPath = Files.writeString(tempDir.resolve("src/TypeErr.res"), "let bad: int = \"not_an_int\"\n", StandardCharsets.UTF_8);
            VirtualFile errVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(errPath);
            assertNotNull(errVf);

            ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
            ORResolvedCompiler<?> resolved = compilerManager.getCompiler(errVf);
            assertInstanceOf(resolved, ResResolvedCompiler.class);
            ResResolvedCompiler resCompiler = (ResResolvedCompiler) resolved;

            myFixture.openFileInEditor(errVf);
            PsiFile errPsi = PsiManager.getInstance(getProject()).findFile(errVf);
            assertNotNull(errPsi);
            ORErrorAnnotator.InitialInfo<ResResolvedCompiler> errInit =
                    ResErrorAnnotator.collectInformation(resCompiler, myFixture.getEditor(), errPsi);
            assertNotNull("collectInformation should succeed immediately after ResCompiler build", errInit);
            ORErrorAnnotator.AnnotationResult errResult = ResErrorAnnotator.doAnnotate(errInit);
            assertNotNull(errResult);
            assertSize(1, errResult.outputInfo());
            OutputInfo errInfo = errResult.outputInfo().getFirst();
            assertTrue("Expected real type error diagnostic", errInfo.isError);
            assertTrue("Unexpected error message: " + errInfo.message, errInfo.message.contains("string"));
        } finally {
            safeDeleteTempProject(tempDir);
        }
    }

    // -------------------------------------------------------------------------
    // PR-2 (monorepo plan): Real v12 save on first tab + mid-build fix save
    // -------------------------------------------------------------------------

    @Test
    public void test_real_v12_save_on_first_tab_and_mid_build_fix_recovers_zero_errors() throws Exception {
        Path protoDir = resolveRealRescriptProtoDir();
        Assume.assumeTrue("Skipping external-binary test: rescript@12.3.1 not found", protoDir != null);

        Path tempDir = Files.createTempDirectory("rescript-v12-e2e-rebuild").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString(), protoDir.toRealPath().toString());
        VirtualFile rootVf = null;
        VirtualFile mainVf = null;
        try {
            Files.createSymbolicLink(tempDir.resolve("node_modules"), protoDir.resolve("node_modules"));
            Files.createDirectories(tempDir.resolve("src"));
            Files.writeString(tempDir.resolve("rescript.json"), """
                    {
                      "name": "e2e-rebuild",
                      "sources": [{ "dir": "src", "subdirs": true }],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs",
                      "jsx": { "version": 4 }
                    }
                    """, StandardCharsets.UTF_8);

            Path mainPath = Files.writeString(tempDir.resolve("src/Main.res"), "let answer: int = 1\n", StandardCharsets.UTF_8);

            rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            PsiTestUtil.addContentRoot(getModule(), rootVf);

            mainVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(mainPath);
            assertNotNull(mainVf);

            myFixture.openFileInEditor(mainVf);
            OREditorTracker.ensureInitialized(getProject());

            Document doc = FileDocumentManager.getInstance().getDocument(mainVf);
            assertNotNull(doc);
            ResCompiler compiler = getProject().getService(ResCompiler.class);

            // 1. Introduce a type error in the first opened tab and save
            WriteCommandAction.runWriteCommandAction(getProject(), () -> doc.setText("let answer: int = \"broken\"\n"));
            FileDocumentManager.getInstance().saveDocument(doc);

            // Start build immediately on the broken file, then fix and save while the build is in flight
            AtomicBoolean firstBuildDone = new AtomicBoolean(false);
            compiler.run(mainVf, CliType.Rescript.MAKE, _void -> firstBuildDone.set(true));

            WriteCommandAction.runWriteCommandAction(getProject(), () -> doc.setText("let answer: int = 42\n"));
            FileDocumentManager.getInstance().saveDocument(doc);

            Path generatedMjs = tempDir.resolve("src/Main.res.mjs");
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for coalesced rebuild to emit fixed Main.res.mjs",
                    () -> {
                        if (!firstBuildDone.get() || !compiler.isAvailable() || !Files.isRegularFile(generatedMjs)) {
                            return false;
                        }
                        try {
                            return Files.readString(generatedMjs, StandardCharsets.UTF_8).contains("42");
                        } catch (IOException e) {
                            return false;
                        }
                    },
                    30);

            String mjsContent = Files.readString(generatedMjs, StandardCharsets.UTF_8);
            assertTrue("Expected Main.res.mjs to reflect fixed code (42), got:\n" + mjsContent, mjsContent.contains("42"));
            assertTrue("Expected lib/bs/compiler-info.json after rebuild", Files.isRegularFile(tempDir.resolve("lib/bs/compiler-info.json")));

            ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
            ORResolvedCompiler<?> resolved = compilerManager.getCompiler(mainVf);
            assertInstanceOf(resolved, ResResolvedCompiler.class);
            ResResolvedCompiler resCompiler = (ResResolvedCompiler) resolved;

            PsiFile mainPsi = PsiManager.getInstance(getProject()).findFile(mainVf);
            assertNotNull(mainPsi);
            ORErrorAnnotator.InitialInfo<ResResolvedCompiler> init =
                    ResErrorAnnotator.collectInformation(resCompiler, myFixture.getEditor(), mainPsi);
            assertNotNull("collectInformation should succeed after rebuild", init);
            ORErrorAnnotator.AnnotationResult result = ResErrorAnnotator.doAnnotate(init);
            assertNotNull(result);
            assertEmpty("Expected zero ResErrorAnnotator diagnostics after fixed save", result.outputInfo());
        } finally {
            if (mainVf != null) {
                FileEditorManager.getInstance(getProject()).closeFile(mainVf);
            }
            if (rootVf != null) {
                PsiTestUtil.removeContentEntry(getModule(), rootVf);
            }
            safeDeleteTempProject(tempDir);
        }
    }

    @Test
    public void test_monorepo_v12_clean_build_cross_package_diagnostics_and_indexing() throws Exception {
        Path protoDir = resolveRealRescriptProtoDir();
        Assume.assumeTrue("Skipping external-binary test: rescript@12.3.1 not found", protoDir != null);

        String platformPkg = ORPlatform.getRescriptPlatformPackage();
        assertNotNull(platformPkg);

        Path protoNodeModules = protoDir.toRealPath().resolve("node_modules");
        Path platformSrc = protoNodeModules.resolve(platformPkg);
        Path runtimeSrc = protoNodeModules.resolve("@rescript/runtime");
        Path rescriptPkgSrc = protoNodeModules.resolve("rescript");
        Assume.assumeTrue("Skipping external-binary test: @rescript/runtime not found", Files.isDirectory(runtimeSrc));

        Path tempDir = Files.createTempDirectory("rescript-v12-e2e-monorepo").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString(), protoNodeModules.toString());

        VirtualFile rootVf = null;
        VirtualFile sharedVf = null;
        VirtualFile appVf = null;
        try {
            Files.writeString(tempDir.resolve("rescript.json"), """
                    {
                      "name": "mono-e2e-root",
                      "sources": [],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs",
                      "dependencies": ["@acme/shared", "@acme/app"]
                    }
                    """, StandardCharsets.UTF_8);

            Path sharedDir = tempDir.resolve("packages/shared");
            Files.createDirectories(sharedDir.resolve("src"));
            Files.writeString(sharedDir.resolve("rescript.json"), """
                    {
                      "name": "@acme/shared",
                      "namespace": true,
                      "sources": [{ "dir": "src", "subdirs": true }],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs"
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(sharedDir.resolve("src/Greeter.res"),
                    "let greet = (name: string) => \"Hello \" ++ name\n", StandardCharsets.UTF_8);

            Path appDir = tempDir.resolve("packages/app");
            Files.createDirectories(appDir.resolve("src"));
            Files.writeString(appDir.resolve("rescript.json"), """
                    {
                      "name": "@acme/app",
                      "sources": [{ "dir": "src", "subdirs": true }],
                      "package-specs": [{ "module": "esmodule", "in-source": true }],
                      "suffix": ".res.mjs",
                      "dependencies": ["@acme/shared"]
                    }
                    """, StandardCharsets.UTF_8);
            Files.writeString(appDir.resolve("src/App.res"),
                    "let message = AcmeShared.Greeter.greet(\"world\")\n", StandardCharsets.UTF_8);

            Path nmRescript = tempDir.resolve("node_modules/@rescript");
            Path nmAcme = tempDir.resolve("node_modules/@acme");
            Files.createDirectories(nmRescript);
            Files.createDirectories(nmAcme);
            Files.createSymbolicLink(nmRescript.resolve(platformSrc.getFileName()), platformSrc);
            Files.createSymbolicLink(nmRescript.resolve("runtime"), runtimeSrc);
            if (Files.isDirectory(rescriptPkgSrc)) {
                Files.createSymbolicLink(tempDir.resolve("node_modules/rescript"), rescriptPkgSrc);
            }
            Path sharedLink = nmAcme.resolve("shared");
            Path appLink = nmAcme.resolve("app");
            Files.createSymbolicLink(sharedLink, Paths.get("../../packages/shared"));
            Files.createSymbolicLink(appLink, Paths.get("../../packages/app"));

            rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            PsiTestUtil.addContentRoot(getModule(), rootVf);

            VirtualFile rootConfigVf = rootVf.findChild("rescript.json");
            VirtualFile sharedConfigVf = rootVf.findFileByRelativePath("packages/shared/rescript.json");
            VirtualFile appConfigVf = rootVf.findFileByRelativePath("packages/app/rescript.json");
            sharedVf = rootVf.findFileByRelativePath("packages/shared/src/Greeter.res");
            appVf = rootVf.findFileByRelativePath("packages/app/src/App.res");
            assertNotNull(rootConfigVf);
            assertNotNull(sharedConfigVf);
            assertNotNull(appConfigVf);
            assertNotNull(sharedVf);
            assertNotNull(appVf);

            assertEquals(rootConfigVf, ResPlatform.findBuildRootConfig(getProject(), sharedVf));
            assertEquals(rootConfigVf, ResPlatform.findBuildRootConfig(getProject(), appVf));

            ResCompiler compiler = getProject().getService(ResCompiler.class);

            AtomicBoolean cleanDone = new AtomicBoolean(false);
            compiler.run(sharedVf, CliType.Rescript.CLEAN, _v -> cleanDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for monorepo clean", cleanDone::get, 30);

            AtomicBoolean buildDone = new AtomicBoolean(false);
            compiler.run(sharedVf, CliType.Rescript.MAKE, _v -> buildDone.set(true));
            PlatformTestUtil.waitWithEventsDispatching("Timed out waiting for monorepo build", buildDone::get, 30);

            assertNotNull(rootVf.findFileByRelativePath("packages/shared/lib/bs/compiler-info.json"));
            assertNotNull(rootVf.findFileByRelativePath("packages/app/lib/bs/compiler-info.json"));
            assertTrue(Files.isRegularFile(sharedDir.resolve("src/Greeter.res.mjs")));
            assertTrue(Files.isRegularFile(appDir.resolve("src/App.res.mjs")));

            ORErrorAnnotator.AnnotationResult initialAppResult = annotateWithResCompiler(appVf);
            assertNotNull(initialAppResult);
            assertTrue("Expected zero errors on initial monorepo build, got: " + initialAppResult.outputInfo(),
                    initialAppResult.outputInfo().stream().noneMatch(info -> info.isError));

            myFixture.openFileInEditor(sharedVf);
            myFixture.openFileInEditor(appVf);
            OREditorTracker.ensureInitialized(getProject());

            Document sharedDoc = FileDocumentManager.getInstance().getDocument(sharedVf);
            assertNotNull(sharedDoc);
            Path greeterMjs = sharedDir.resolve("src/Greeter.res.mjs");
            WriteCommandAction.runWriteCommandAction(getProject(),
                    () -> sharedDoc.setText("let greet = (count: int) => count + 1\n"));
            FileDocumentManager.getInstance().saveDocument(sharedDoc);

            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for automatic monorepo rebuild after editing packages/shared",
                    () -> {
                        if (!compiler.isAvailable() || !Files.isRegularFile(greeterMjs)) {
                            return false;
                        }
                        try {
                            return Files.readString(greeterMjs, StandardCharsets.UTF_8).contains("+ 1");
                        } catch (IOException e) {
                            return false;
                        }
                    },
                    30);

            ORErrorAnnotator.AnnotationResult brokenAppResult = annotateWithResCompiler(appVf);
            assertNotNull(brokenAppResult);
            assertTrue("Expected type error in packages/app/src/App.res after breaking packages/shared",
                    brokenAppResult.outputInfo().stream().anyMatch(info -> info.isError));

            RescriptConsoleFilter consoleFilter = new RescriptConsoleFilter(getProject());
            String errorLine = "  packages/app/src/App.res:1:39-46\n";
            Filter.Result filterResult = consoleFilter.applyFilter(errorLine, errorLine.length());
            assertNotNull("Expected monorepo-relative error line to match console filter", filterResult);
            OpenFileHyperlinkInfo appLinkInfo = filterResult.getResultItems().stream()
                    .map(Filter.ResultItem::getHyperlinkInfo)
                    .filter(OpenFileHyperlinkInfo.class::isInstance)
                    .map(OpenFileHyperlinkInfo.class::cast)
                    .findFirst()
                    .orElse(null);
            assertNotNull("Expected OpenFileHyperlinkInfo for packages/app/src/App.res", appLinkInfo);
            assertHyperlinkLocation(appLinkInfo, appVf, 0, 38);

            Document appDoc = FileDocumentManager.getInstance().getDocument(appVf);
            assertNotNull(appDoc);
            Path appMjs = appDir.resolve("src/App.res.mjs");
            WriteCommandAction.runWriteCommandAction(getProject(),
                    () -> appDoc.setText("let message = AcmeShared.Greeter.greet(42)\n"));
            FileDocumentManager.getInstance().saveDocument(appDoc);

            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for automatic monorepo rebuild after fixing packages/app",
                    () -> {
                        if (!compiler.isAvailable() || !Files.isRegularFile(appMjs)) {
                            return false;
                        }
                        try {
                            return Files.readString(appMjs, StandardCharsets.UTF_8).contains("42");
                        } catch (IOException e) {
                            return false;
                        }
                    },
                    30);

            ORErrorAnnotator.AnnotationResult fixedAppResult = annotateWithResCompiler(appVf);
            assertNotNull(fixedAppResult);
            assertTrue("Expected zero errors after fixing packages/app/src/App.res, got: " + fixedAppResult.outputInfo(),
                    fixedAppResult.outputInfo().stream().noneMatch(info -> info.isError));

            BsConfig appConfig = BsConfigReader.read(appConfigVf);
            assertContainsElements(appConfig.getDependencies(), "@acme/shared", "@rescript/runtime");

            ORJsLibraryManager jsLibraryManager = new ORJsLibraryManager();
            jsLibraryManager.execute(getProject(), new Continuation<>() {
                @Override
                public @NotNull CoroutineContext getContext() {
                    return EmptyCoroutineContext.INSTANCE;
                }

                @Override
                public void resumeWith(@NotNull Object o) {
                }
            });
            JSLibraryManager ideJsLibraryManager = JSLibraryManager.getInstance(getProject());
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for ORJsLibraryManager to register hoisted monorepo dependencies",
                    () -> {
                        ScriptingLibraryModel model = ideJsLibraryManager.getLibraryByName("Bucklescript");
                        if (model == null) {
                            return false;
                        }
                        Set<String> paths = model.getSourceFiles().stream().map(VirtualFile::getPath).collect(Collectors.toSet());
                        boolean hasShared = paths.contains(sharedLink.toString()) || paths.contains(sharedDir.toString());
                        boolean hasRuntime = paths.contains(tempDir.resolve("node_modules/@rescript/runtime").toString())
                                || paths.contains(runtimeSrc.toString());
                        return hasShared && hasRuntime;
                    },
                    15);
            ScriptingLibraryModel jsLibModel = ideJsLibraryManager.getLibraryByName("Bucklescript");
            assertNotNull("Expected Bucklescript JS library to be created", jsLibModel);
            Set<String> resolvedPaths = jsLibModel.getSourceFiles().stream().map(VirtualFile::getPath).collect(Collectors.toSet());
            assertTrue("Expected @acme/shared in hoisted JS library deps: " + resolvedPaths,
                    resolvedPaths.contains(sharedLink.toString()) || resolvedPaths.contains(sharedDir.toString()));
            assertTrue("Expected hoisted @rescript/runtime in JS library deps: " + resolvedPaths,
                    resolvedPaths.contains(tempDir.resolve("node_modules/@rescript/runtime").toString())
                            || resolvedPaths.contains(runtimeSrc.toString()));

            NamespaceIndex namespaceIndex = new NamespaceIndex();
            Map<String, Void> indexedNamespaces = namespaceIndex.getIndexer().map(
                    FileContentImpl.createByFile(sharedConfigVf, getProject()));
            assertTrue("Expected AcmeShared namespace to be indexed from packages/shared/rescript.json",
                    indexedNamespaces.containsKey("AcmeShared"));
            Collection<String> allNamespaceKeys = FileBasedIndex.getInstance().getAllKeys(
                    namespaceIndex.getName(), getProject());
            assertTrue("Expected FileBasedIndex to contain AcmeShared, actual: " + allNamespaceKeys,
                    allNamespaceKeys.contains("AcmeShared"));
        } finally {
            if (appVf != null) {
                FileEditorManager.getInstance(getProject()).closeFile(appVf);
            }
            if (sharedVf != null) {
                FileEditorManager.getInstance(getProject()).closeFile(sharedVf);
            }
            if (rootVf != null) {
                PsiTestUtil.removeContentEntry(getModule(), rootVf);
            }
            safeDeleteTempProject(tempDir);
        }
    }

    @Test
    public void test_monorepo_v10_v11_pinned_dependencies_config_and_reverse_rebuild() throws IOException {
        String hostOs = ORPlatform.getOsPrefix();
        assertNotNull(hostOs);

        Path tempDir = Files.createTempDirectory("rescript-v11-e2e-pinned").toRealPath();
        VfsRootAccess.allowRootAccess(getTestRootDisposable(), tempDir.toString());

        VirtualFile rootVf = null;
        VirtualFile sharedVf = null;
        try {
            Path buildLog = tempDir.resolve("builds.log");
            Path legacyBin = tempDir.resolve("node_modules/rescript").resolve(hostOs).resolve("rescript");
            Files.createDirectories(legacyBin.getParent());
            Files.writeString(legacyBin,
                    "#!/bin/sh\n" +
                            "if [ \"$1\" = \"-V\" ]; then echo 'ReScript 11.1.4'; exit 0; fi\n" +
                            "echo \"$(basename \"$PWD\"):$1\" >> \"" + buildLog + "\"\n" +
                            "exit 0\n",
                    StandardCharsets.UTF_8);
            assertTrue(legacyBin.toFile().setExecutable(true));

            Files.createDirectories(tempDir.resolve("packages/shared/src"));
            Files.writeString(tempDir.resolve("packages/shared/rescript.json"),
                    "{\"name\": \"shared\", \"sources\": [{\"dir\": \"src\"}]}", StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("packages/shared/src/Shared.res"),
                    "let x = 1\n", StandardCharsets.UTF_8);

            Files.createDirectories(tempDir.resolve("packages/app/src"));
            Files.writeString(tempDir.resolve("packages/app/rescript.json"),
                    "{\"name\": \"app\", \"dependencies\": [\"shared\"], \"pinned-dependencies\": [\"shared\"], \"sources\": [{\"dir\": \"src\"}]}",
                    StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("packages/app/src/App.res"),
                    "let y = Shared.x\n", StandardCharsets.UTF_8);

            rootVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(tempDir);
            assertNotNull(rootVf);
            rootVf.refresh(false, true);
            PsiTestUtil.addContentRoot(getModule(), rootVf);

            VirtualFile sharedConfigVf = rootVf.findFileByRelativePath("packages/shared/rescript.json");
            VirtualFile appConfigVf = rootVf.findFileByRelativePath("packages/app/rescript.json");
            sharedVf = rootVf.findFileByRelativePath("packages/shared/src/Shared.res");
            assertNotNull(sharedConfigVf);
            assertNotNull(appConfigVf);
            assertNotNull(sharedVf);

            BsConfig appConfig = BsConfigReader.read(appConfigVf);
            assertContainsElements(appConfig.getPinnedDependencies(), "shared");
            assertEquals(sharedConfigVf, ResPlatform.findBuildRootConfig(getProject(), sharedVf));
            assertEquals(List.of(appConfigVf), ResPlatform.findDependentPinnedConfigs(getProject(), sharedConfigVf));

            myFixture.openFileInEditor(sharedVf);
            OREditorTracker.ensureInitialized(getProject());

            Document sharedDoc = FileDocumentManager.getInstance().getDocument(sharedVf);
            assertNotNull(sharedDoc);
            WriteCommandAction.runWriteCommandAction(getProject(), () -> sharedDoc.setText("let x = 2\n"));
            FileDocumentManager.getInstance().saveDocument(sharedDoc);

            ResCompiler compiler = getProject().getService(ResCompiler.class);
            PlatformTestUtil.waitWithEventsDispatching(
                    "Timed out waiting for v11 shared + reverse-dependency app builds",
                    () -> {
                        if (!Files.isRegularFile(buildLog) || !compiler.isAvailable()) {
                            return false;
                        }
                        try {
                            return Files.readAllLines(buildLog, StandardCharsets.UTF_8).size() >= 2;
                        } catch (IOException e) {
                            return false;
                        }
                    },
                    15);

            assertEquals(List.of("shared:build", "app:build"), Files.readAllLines(buildLog, StandardCharsets.UTF_8));
        } finally {
            if (sharedVf != null) {
                FileEditorManager.getInstance(getProject()).closeFile(sharedVf);
            }
            if (rootVf != null) {
                PsiTestUtil.removeContentEntry(getModule(), rootVf);
            }
            safeDeleteTempProject(tempDir);
        }
    }

    private @Nullable ORErrorAnnotator.AnnotationResult annotateWithResCompiler(@NotNull VirtualFile file) {
        PsiFile psiFile = PsiManager.getInstance(getProject()).findFile(file);
        assertNotNull(psiFile);
        ORCompilerManager compilerManager = getProject().getService(ORCompilerManager.class);
        ORResolvedCompiler<?> resolved = compilerManager.getCompiler(file);
        assertInstanceOf(resolved, ResResolvedCompiler.class);
        myFixture.openFileInEditor(file);
        ORErrorAnnotator.InitialInfo<ResResolvedCompiler> init =
                ResErrorAnnotator.collectInformation((ResResolvedCompiler) resolved, myFixture.getEditor(), psiFile);
        assertNotNull("Expected InitialInfo for " + file.getPath(), init);
        return ResErrorAnnotator.doAnnotate(init);
    }

    // -------------------------------------------------------------------------
    // Backward compatibility: ReasonML (.re) and OCaml (.ml) highlighting
    // -------------------------------------------------------------------------

    @Test
    public void test_backward_compatibility_reasonml_and_ocaml_highlighting() {
        String reasonCode = """
                module Greeter = {
                  type user = {
                    name: string,
                    age: int,
                  };

                  let greet = (u: user) =>
                    switch (u.age) {
                    | 0 => "newborn"
                    | _ => "hello " ++ u.name
                    };
                };

                let result = Greeter.greet({name: "Alice", age: 30});
                """;
        PsiFile reFile = myFixture.configureByText("Compat.re", reasonCode);
        assertNoPsiErrors(reFile);
        assertNoHighlightErrors(myFixture.doHighlighting());

        String ocamlCode = """
                module Math = struct
                  type pair = { x : int; y : int }

                  let sum p =
                    match p with
                    | { x; y } -> x + y
                end

                let total = Math.sum { Math.x = 10; y = 20 }
                """;
        PsiFile mlFile = myFixture.configureByText("Compat.ml", ocamlCode);
        assertNoPsiErrors(mlFile);
        assertNoHighlightErrors(myFixture.doHighlighting());
    }
}
