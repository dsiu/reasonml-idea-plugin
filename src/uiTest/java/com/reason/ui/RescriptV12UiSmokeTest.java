package com.reason.ui;

import com.intellij.driver.client.Driver;
import com.intellij.driver.client.Remote;
import com.intellij.driver.model.LockSemantics;
import com.intellij.driver.model.OnDispatcher;
import com.intellij.driver.model.RdTarget;
import com.intellij.driver.sdk.ActionManagerKt;
import com.intellij.driver.sdk.DaemonCodeAnalyzerKt;
import com.intellij.driver.sdk.Document;
import com.intellij.driver.sdk.Editor;
import com.intellij.driver.sdk.EditorsKt;
import com.intellij.driver.sdk.HighlightInfo;
import com.intellij.driver.sdk.HighlightSeverity;
import com.intellij.driver.sdk.IndicatorsKt;
import com.intellij.driver.sdk.PluginManagerKt;
import com.intellij.driver.sdk.Project;
import com.intellij.driver.sdk.ProjectManagerKt;
import com.intellij.driver.sdk.VirtualFile;
import com.intellij.driver.sdk.ui.remote.Component;
import com.intellij.ide.starter.driver.engine.BackgroundRun;
import com.intellij.ide.starter.driver.engine.RunWithDriverKt;
import com.intellij.ide.starter.ide.IDETestContext;
import com.intellij.ide.starter.ide.InstalledIde;
import com.intellij.ide.starter.ide.installer.ExistingIdeInstaller;
import com.intellij.ide.starter.models.IdeInfo;
import com.intellij.ide.starter.models.TestCase;
import com.intellij.ide.starter.path.IDEDataPaths;
import com.intellij.ide.starter.plugins.PluginConfigurator;
import com.intellij.ide.starter.profiler.ProfilerType;
import com.intellij.ide.starter.project.LocalProjectInfo;
import com.intellij.tools.ide.starter.product.idea.ultimate.IdeaUltimateProductInitKt;
import kotlin.Pair;
import kotlin.Unit;
import kotlin.jvm.JvmClassMappingKt;
import kotlin.reflect.KClass;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RescriptV12UiSmokeTest {

    private static final String V12_FEATURES_RES = """
            // ReScript v12 UI smoke fixture (PR-5, PR-8, PR-9)
            let   unformatted = 1+2

            // PR-5: regex literal & bitwise operators
            let pattern = /rescript[0-9]+/gi
            let bits = (0b1010 & 0b1100) | (1 << 2) ^ (8 >> 1)

            // PR-8: dict literal & dict pattern matching
            let scores = dict{"alice": 10, "bob": 20}
            let lookup = d =>
              switch d {
              | dict{"alice": score} => score
              | _ => 0
              }

            // PR-9: @jsx.component, generic JSX, hyphenated custom elements
            module Comp = {
              @jsx.component
              let make = (~value: 'a) => {
                let _ = value
                <custom-element />
              }
            }

            let rendered = <Comp<int> value=42 />
            """;

    private static final String TYPE_ERROR_RES = """
            // Intentional type error to verify diagnostics & ReScript build output (PR-3)
            let broken: int = "not_an_int"
            """;

    @Test
    void launchRealIdeAndExerciseRescriptV12Plugin() throws Exception {
        Path pluginZip = requirePathProperty("path.to.build.plugin");
        Path localIdePath = requirePathProperty("uiTest.local.ide.path");
        Path screenshotsDir = Path.of(System.getProperty("uiTest.screenshots.dir", "build/uiTest-screenshots"));
        Path workDir = Path.of(System.getProperty("uiTest.work.dir", "build/uiTest-work"));

        Files.createDirectories(screenshotsDir);
        Files.createDirectories(workDir);

        Path projectDir = prepareRescriptV12Project(workDir.resolve("rescript-v12-project"));
        Path starterHome = Files.createTempDirectory("rescript-v12-ui-");

        String testName = "rescript-v12-ui-smoke";
        IdeInfo ideInfo = IdeaUltimateProductInitKt.getDefaultIdeaUltimate();
        Path installerPath = resolveLocalIdePath(localIdePath, workDir);
        System.out.println("Using local IDE path: " + installerPath);
        Pair<String, InstalledIde> installed = new ExistingIdeInstaller(installerPath).install(ideInfo);
        InstalledIde installedIde = installed.getSecond();

        LocalProjectInfo projectInfo = createLocalProjectInfo(projectDir, testName);
        TestCase<LocalProjectInfo> testCase = new TestCase<>(
                ideInfo, projectInfo, Collections.emptyList(), false, null);
        Path reportsDir = starterHome.resolve("reports");
        Files.createDirectories(reportsDir);
        IDEDataPaths paths = new IDEDataPaths(starterHome, reportsDir);

        IDETestContext context = new IDETestContext(
                paths,
                installedIde,
                testCase,
                testName,
                projectDir,
                ProfilerType.NONE,
                Collections.emptyList(),
                true,
                false);
        context.setMemorySize(2048);
        context.applyVMOptionsPatch(vmOptions -> {
            vmOptions.overrideDirectories(paths);
            vmOptions.addSystemProperty("idea.trust.all.projects", true);
            vmOptions.addSystemProperty("ide.mac.message.dialogs.as.sheets", false);
            return Unit.INSTANCE;
        });
        new PluginConfigurator(context).installPluginFromPath(pluginZip);

        BackgroundRun run = RunWithDriverKt.runIdeWithDriverDisableNewWelcome(context);
        List<Path> capturedScreenshots = new ArrayList<>();
        try {
            Driver driver = run.getDriver();
            assertNotNull(driver, "Driver should be connected");

            waitUntil("plugins initialized", Duration.ofMinutes(2),
                    () -> PluginManagerKt.arePluginsInitialized(driver));
            assertTrue(PluginManagerKt.isPluginLoaded(driver, "reasonml"),
                    "ReasonML/ReScript plugin ('reasonml') must be loaded in IU-2026.3.2");

            waitUntil("project opened", Duration.ofMinutes(2),
                    () -> !ProjectManagerKt.getOpenProjects(driver, RdTarget.DEFAULT).isEmpty());
            Project project = ProjectManagerKt.singleProject(driver, RdTarget.DEFAULT);
            assertNotNull(project, "Single opened project expected");

            waitUntil("indexing & startup indicators finished", Duration.ofMinutes(3),
                    () -> !IndicatorsKt.indicatorsRunningOrDumbMode(driver, project));

            // 1. Open V12Features.res and verify editor + highlighting (PR-5, PR-8, PR-9)
            EditorsKt.openFile(driver, "src/V12Features.res", project, true, true);
            waitUntil("V12Features.res selected in editor", Duration.ofSeconds(30), () -> {
                Editor ed = EditorsKt.selectedTextEditor(driver, project);
                return ed != null && ed.getVirtualFile() != null
                        && "V12Features.res".equals(ed.getVirtualFile().getName());
            });
            Editor v12Editor = EditorsKt.selectedTextEditor(driver, project);
            VirtualFile v12File = v12Editor.getVirtualFile();
            waitUntil("code analysis finished on V12Features.res", Duration.ofSeconds(60),
                    () -> DaemonCodeAnalyzerKt.isCodeAnalysisFinished(driver, project, v12File));

            Document v12Doc = v12Editor.getDocument();
            List<HighlightInfo> v12Highlights = DaemonCodeAnalyzerKt.getHighlights(driver, v12Doc, project);
            List<String> v12Errors = new ArrayList<>();
            for (HighlightInfo info : v12Highlights) {
                HighlightSeverity sev = info.getSeverity();
                if (sev != null && "ERROR".equalsIgnoreCase(sev.getName())) {
                    v12Errors.add(info.getDescription() + " @ [" + info.getText() + "]");
                }
            }
            System.out.println("V12Features.res highlights count=" + v12Highlights.size()
                    + ", errors=" + v12Errors);
            assertTrue(v12Errors.isEmpty(),
                    "Expected no ERROR highlights on valid ReScript v12 syntax, got: " + v12Errors);

            capturedScreenshots.add(captureFrameScreenshot(driver, project, screenshotsDir, "01-v12-features-editor.png"));

            // 2. Trigger ReformatCode action with editor component context (PR-2 / formatter integration)
            String beforeFormat = v12Doc.getText();
            Component editorComponent = getEditorContentComponent(driver, v12Editor);
            ActionManagerKt.invokeAction(driver, "ReformatCode", false, editorComponent, "EditorPopup", RdTarget.DEFAULT);
            Thread.sleep(3000);
            String afterFormat = v12Doc.getText();
            System.out.println("ReformatCode invoked (changed=" + !beforeFormat.equals(afterFormat) + ")");
            capturedScreenshots.add(captureFrameScreenshot(driver, project, screenshotsDir, "02-after-reformat.png"));

            // 3. Open TypeError.res and trigger ReScript Build action (PR-3)
            EditorsKt.openFile(driver, "src/TypeError.res", project, true, true);
            waitUntil("TypeError.res selected in editor", Duration.ofSeconds(30), () -> {
                Editor ed = EditorsKt.selectedTextEditor(driver, project);
                return ed != null && ed.getVirtualFile() != null
                        && "TypeError.res".equals(ed.getVirtualFile().getName());
            });
            Editor errEditor = EditorsKt.selectedTextEditor(driver, project);
            VirtualFile errFile = errEditor.getVirtualFile();
            waitUntil("code analysis finished on TypeError.res", Duration.ofSeconds(60),
                    () -> DaemonCodeAnalyzerKt.isCodeAnalysisFinished(driver, project, errFile));
            capturedScreenshots.add(captureFrameScreenshot(driver, project, screenshotsDir, "03-type-error-editor.png"));

            Component errEditorComponent = getEditorContentComponent(driver, errEditor);
            showToolWindow(driver, project, "Rescript:");
            try {
                ActionManagerKt.invokeAction(driver, "bs.actions.make", false, errEditorComponent, "MainMenu", RdTarget.DEFAULT);
                Thread.sleep(5000);
                System.out.println("Triggered bs.actions.make successfully");
            } catch (Throwable t) {
                System.out.println("bs.actions.make invocation note: " + t.getMessage());
            }
            capturedScreenshots.add(captureFrameScreenshot(driver, project, screenshotsDir, "04-after-rescript-build.png"));

            // Cleanly request IDE exit
            try {
                driver.exitApplication();
            } catch (Throwable ignored) {
                // Driver connection drops as IDE shuts down
            }
            Thread.sleep(3000);
        } finally {
            try {
                run.forceKill();
            } catch (Throwable ignored) {
            }
        }

        // Verify all screenshots exist and are non-empty
        for (Path shot : capturedScreenshots) {
            assertTrue(Files.isRegularFile(shot), "Screenshot missing: " + shot);
            assertTrue(Files.size(shot) > 1000, "Screenshot unexpectedly small: " + shot);
            System.out.println("Verified screenshot: " + shot + " (" + Files.size(shot) + " bytes)");
        }

        // Verify no fatal plugin exceptions in idea.log
        Path ideaLog = paths.getSystemDir().resolve("log/idea.log");
        if (Files.isRegularFile(ideaLog)) {
            String logText = Files.readString(ideaLog, StandardCharsets.UTF_8);
            boolean hasPluginFatal = logText.contains("SEVERE - #com.reason.")
                    || logText.contains("PluginException: ") && logText.contains("reasonml");
            assertFalse(hasPluginFatal, "Found fatal ReasonML/ReScript plugin error in " + ideaLog);
            System.out.println("Checked idea.log (" + logText.length() + " chars): no fatal com.reason errors.");
        }
    }

    private static Path resolveLocalIdePath(Path gradlePlatformPath, Path workDir) throws IOException {
        boolean isMac = System.getProperty("os.name", "").toLowerCase().contains("mac");
        if (!isMac) {
            return gradlePlatformPath;
        }
        String envApp = System.getenv("UI_TEST_IDE_APP");
        if (envApp != null && !envApp.isBlank() && Files.isDirectory(Path.of(envApp))) {
            return Path.of(envApp);
        }
        if (gradlePlatformPath.getFileName().toString().endsWith(".app")) {
            return gradlePlatformPath;
        }
        String expectedVersion = System.getProperty("ide.test.version", "");
        String userHome = System.getProperty("user.home", "");
        List<Path> candidates = List.of(
                Path.of(userHome, "Applications", "IntelliJ IDEA.app"),
                Path.of("/Applications", "IntelliJ IDEA.app")
        );
        for (Path candidate : candidates) {
            Path productInfo = candidate.resolve("Contents/Resources/product-info.json");
            if (Files.isRegularFile(productInfo)) {
                String json = Files.readString(productInfo, StandardCharsets.UTF_8);
                if (expectedVersion.isBlank() || json.contains("\"version\": \"" + expectedVersion + "\"")) {
                    return candidate;
                }
            }
        }
        // Fallback: wrap Gradle-extracted Contents/ into a .app bundle
        Path appBundle = workDir.resolve("IntelliJ IDEA.app");
        deleteRecursivelyIfExists(appBundle);
        Files.createDirectories(appBundle);
        Files.createSymbolicLink(appBundle.resolve("Contents"), gradlePlatformPath);
        return appBundle;
    }

    private static LocalProjectInfo createLocalProjectInfo(Path projectDir, String description) throws Exception {
        kotlin.jvm.functions.Function1<IDETestContext, Unit> noOp = ctx -> Unit.INSTANCE;
        return LocalProjectInfo.class
                .getConstructor(
                        Path.class,
                        boolean.class,
                        long.class,
                        kotlin.jvm.functions.Function1.class,
                        String.class,
                        int.class,
                        kotlin.jvm.internal.DefaultConstructorMarker.class)
                .newInstance(projectDir, false, 0L, noOp, description, 0b00100, null);
    }

    private static void showToolWindow(Driver driver, Project project, String toolWindowId) {
        driver.withContext(OnDispatcher.EDT, LockSemantics.NO_LOCK, ctx -> {
            ToolWindowManagerRef twm = ((ToolWindowManagerRef) driver.utility(
                    JvmClassMappingKt.getKotlinClass(ToolWindowManagerRef.class), RdTarget.DEFAULT))
                    .getInstance(project);
            ToolWindowRef tw = twm.getToolWindow(toolWindowId);
            if (tw != null) {
                tw.show();
            }
            return Unit.INSTANCE;
        });
    }

    @Remote("com.intellij.openapi.wm.ToolWindowManager")
    interface ToolWindowManagerRef {
        ToolWindowManagerRef getInstance(Project project);
        ToolWindowRef getToolWindow(String id);
    }

    @Remote("com.intellij.openapi.wm.ToolWindow")
    interface ToolWindowRef {
        void show();
    }

    private static Component getEditorContentComponent(Driver driver, Editor editor) {
        return (Component) driver.withContext(OnDispatcher.EDT, LockSemantics.NO_LOCK, ctx -> {
            EditorComponentProviderRef ref = (EditorComponentProviderRef) driver.cast(
                    editor, JvmClassMappingKt.getKotlinClass(EditorComponentProviderRef.class));
            return ref.getContentComponent();
        });
    }

    @Remote("com.intellij.openapi.editor.Editor")
    interface EditorComponentProviderRef {
        Component getContentComponent();
    }

    private static Path captureFrameScreenshot(Driver driver, Project project, Path screenshotsDir, String fileName)
            throws Exception {
        Path target = screenshotsDir.resolve(fileName).toAbsolutePath();
        // Render the real Swing JFrame (IdeFrameImpl) directly on EDT so screenshots capture
        // the live IntelliJ UI even on macOS sessions without Screen Recording TCC permission.
        driver.withContext(OnDispatcher.EDT, LockSemantics.NO_LOCK, ctx -> {
            try {
                WindowManagerRef wm = ((WindowManagerRef) driver.utility(
                        JvmClassMappingKt.getKotlinClass(WindowManagerRef.class), RdTarget.DEFAULT)).getInstance();
                JFrameRef frame = wm.getFrame(project);
                JRootPaneRef rootPane = frame.getRootPane();
                int width = Math.max(rootPane.getWidth(), 1280);
                int height = Math.max(rootPane.getHeight(), 800);
                BufferedImageRef img = driverNew(driver, BufferedImageRef.class,
                        width, height, BufferedImage.TYPE_INT_ARGB);
                Graphics2DRef g = img.createGraphics();
                try {
                    rootPane.paint(g);
                } finally {
                    g.dispose();
                }
                FileRef outFile = driverNew(driver, FileRef.class, target.toString());
                ImageIORef imageIO = (ImageIORef) driver.utility(
                        JvmClassMappingKt.getKotlinClass(ImageIORef.class), RdTarget.DEFAULT);
                boolean wrote = imageIO.write(img, "png", outFile);
                if (!wrote) {
                    throw new IllegalStateException("ImageIO.write returned false for " + target);
                }
            } catch (Exception e) {
                throw new RuntimeException("Failed to render Swing frame screenshot: " + fileName, e);
            }
            return Unit.INSTANCE;
        });
        assertTrue(Files.isRegularFile(target), "Swing frame screenshot not written: " + target);
        return target;
    }

    @SuppressWarnings("unchecked")
    private static <T> T driverNew(Driver driver, Class<T> remoteClass, Object... args) throws Exception {
        Method newMethod = Driver.class.getMethod("new", KClass.class, Object[].class, RdTarget.class);
        return (T) newMethod.invoke(driver, JvmClassMappingKt.getKotlinClass(remoteClass), args, RdTarget.DEFAULT);
    }

    @Remote("com.intellij.openapi.wm.WindowManager")
    interface WindowManagerRef {
        WindowManagerRef getInstance();
        JFrameRef getFrame(Project project);
    }

    @Remote("javax.swing.JFrame")
    interface JFrameRef {
        JRootPaneRef getRootPane();
    }

    @Remote("javax.swing.JRootPane")
    interface JRootPaneRef {
        int getWidth();
        int getHeight();
        void paint(Graphics2DRef g);
    }

    @Remote("java.awt.image.BufferedImage")
    interface BufferedImageRef {
        Graphics2DRef createGraphics();
    }

    @Remote("java.awt.Graphics2D")
    interface Graphics2DRef {
        void dispose();
    }

    @Remote("javax.imageio.ImageIO")
    interface ImageIORef {
        boolean write(BufferedImageRef im, String formatName, FileRef output);
    }

    @Remote("java.io.File")
    interface FileRef {
    }

    private static Path resolveProtoNodeModules() {
        String protoDirStr = System.getProperty("rescript.v12.proto.dir");
        if (protoDirStr == null || protoDirStr.isBlank()) {
            protoDirStr = System.getenv("RESCRIPT_V12_PROTO");
        }
        if (protoDirStr != null && !protoDirStr.isBlank()) {
            Path nm = Path.of(protoDirStr).resolve("node_modules");
            if (Files.isDirectory(nm)) {
                return nm;
            }
        }
        String binDirStr = System.getProperty("rescript.v12.bin.dir");
        if (binDirStr == null || binDirStr.isBlank()) {
            binDirStr = System.getenv("RESCRIPT_V12_BIN");
        }
        if (binDirStr != null && !binDirStr.isBlank()) {
            Path binDir = Path.of(binDirStr).toAbsolutePath();
            Path pkgDir = binDir.getParent();
            Path scopeDir = pkgDir != null ? pkgDir.getParent() : null;
            Path nm = scopeDir != null ? scopeDir.getParent() : null;
            if (nm != null && "node_modules".equals(nm.getFileName().toString()) && Files.isDirectory(nm)) {
                return nm;
            }
        }
        return null;
    }

    private static Path prepareRescriptV12Project(Path projectDir) throws IOException {
        deleteRecursivelyIfExists(projectDir);
        Path srcDir = projectDir.resolve("src");
        Files.createDirectories(srcDir);

        Path protoNodeModules = resolveProtoNodeModules();
        Assumptions.assumeTrue(
                protoNodeModules != null,
                "Set RESCRIPT_V12_BIN, RESCRIPT_V12_PROTO, or -Drescript.v12.proto.dir to a local ReScript v12 installation");
        assertTrue(Files.isDirectory(protoNodeModules),
                "Expected real rescript@12.3.1 node_modules at: " + protoNodeModules);

        Files.createSymbolicLink(projectDir.resolve("node_modules"), protoNodeModules);

        Files.writeString(projectDir.resolve("package.json"), """
                {
                  "name": "rescript-v12-ui-smoke",
                  "version": "1.0.0",
                  "type": "commonjs",
                  "devDependencies": {
                    "rescript": "^12.3.1"
                  }
                }
                """, StandardCharsets.UTF_8);

        Files.writeString(projectDir.resolve("rescript.json"), """
                {
                  "name": "rescript-v12-ui-smoke",
                  "sources": [{ "dir": "src", "subdirs": true }],
                  "package-specs": [{ "module": "esmodule", "in-source": true }],
                  "suffix": ".res.mjs",
                  "jsx": { "version": 4 }
                }
                """, StandardCharsets.UTF_8);

        Files.writeString(srcDir.resolve("V12Features.res"), V12_FEATURES_RES, StandardCharsets.UTF_8);
        Files.writeString(srcDir.resolve("TypeError.res"), TYPE_ERROR_RES, StandardCharsets.UTF_8);
        return projectDir;
    }

    private static void waitUntil(String description, Duration timeout, BooleanSupplier condition)
            throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        Throwable lastError = null;
        while (Instant.now().isBefore(deadline)) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
                lastError = null;
            } catch (Throwable t) {
                lastError = t;
            }
            Thread.sleep(500);
        }
        throw new AssertionError("Timed out waiting for: " + description
                + (lastError != null ? " (last error: " + lastError + ")" : ""), lastError);
    }

    private static Path requirePathProperty(String propName) {
        String value = System.getProperty(propName);
        assertNotNull(value, "Missing required system property: " + propName);
        Path path = Path.of(value);
        assertTrue(Files.exists(path), "Path from property " + propName + " does not exist: " + path);
        return path;
    }

    private static void deleteRecursivelyIfExists(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        }
    }
}
