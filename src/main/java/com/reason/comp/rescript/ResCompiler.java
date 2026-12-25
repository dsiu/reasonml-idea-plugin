package com.reason.comp.rescript;

import com.intellij.codeInsight.daemon.*;
import com.intellij.execution.*;
import com.intellij.execution.configurations.*;
import com.intellij.execution.process.*;
import com.intellij.execution.ui.*;
import com.intellij.openapi.*;
import com.intellij.openapi.application.*;
import com.intellij.openapi.components.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.util.*;
import com.intellij.openapi.vfs.*;
import com.intellij.util.ui.update.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.hints.*;
import com.reason.ide.console.*;
import com.reason.ide.console.rescript.*;
import com.reason.ide.settings.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.io.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.*;

import static com.reason.comp.CliType.Rescript.*;
import static jpsplugin.com.reason.Platform.UTF8;

@Service(Service.Level.PROJECT)
public final class ResCompiler implements ORCompiler, Disposable {
    private static final Log LOG = Log.create("compiler.rescript");
    private static final int REBUILD_DEBOUNCE_MS = 150;
    private static final Object REBUILD_UPDATE_ID = "rescript-rebuild";

    private final Project myProject;
    private final AtomicBoolean myProcessStarted = new AtomicBoolean(false);
    private final AtomicReference<@Nullable PendingBuild> myPendingBuild = new AtomicReference<>();
    private final MergingUpdateQueue myRebuildQueue;
    private volatile @Nullable VirtualFile myActiveConfigDir;

    private record PendingBuild(
            @Nullable VirtualFile sourceFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated) {
    }

    private ResCompiler(@NotNull Project project) {
        myProject = project;
        myRebuildQueue = new MergingUpdateQueue(
                "ResCompiler.rebuild",
                REBUILD_DEBOUNCE_MS,
                true,
                null,
                this,
                null,
                false);
        myRebuildQueue.setRestartTimerOnAdd(true);
    }

    @Override
    public void dispose() {
        myPendingBuild.set(null);
    }

    @Override
    public @NotNull CompilerType getType() {
        return CompilerType.RESCRIPT;
    }

    @Override
    public @NotNull String getFullVersion(@Nullable VirtualFile file) {
        String lastError = null;

        VirtualFile rescriptExecutable = ResPlatform.findRescriptExecutable(myProject, file);
        if (rescriptExecutable != null) {
            try {
                // Use -V (uppercase): -v means --verbose and triggers a build on ReScript v12
                String version = readVersionOutput(rescriptExecutable.getPath(), "-V");
                if (version != null) {
                    return version;
                }
            } catch (IOException e) {
                lastError = e.getMessage();
            }
        }

        VirtualFile bscExecutable = ResPlatform.findBscExecutable(myProject, file);
        if (bscExecutable != null) {
            for (String flag : new String[]{"-v", "-version"}) {
                try {
                    String version = readVersionOutput(bscExecutable.getPath(), flag);
                    if (version != null) {
                        return version;
                    }
                } catch (IOException e) {
                    lastError = e.getMessage();
                }
            }
        }

        if (lastError != null) {
            return "error: " + lastError;
        }
        return rescriptExecutable == null && bscExecutable == null ? "unknown (rescript not found)" : "unknown";
    }

    @VisibleForTesting
    static @Nullable String readVersionOutput(@NotNull String executablePath, @NotNull String flag) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(executablePath, flag);
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process process = null;
        try {
            process = builder.start();
            String firstLine;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF8))) {
                firstLine = reader.readLine();
            }
            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            if (finished && process.exitValue() == 0 && firstLine != null) {
                String trimmed = firstLine.trim();
                return trimmed.isEmpty() ? null : trimmed;
            }
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }

    @Override
    public void runDefault(@NotNull VirtualFile file, @Nullable ORProcessTerminated<Void> onProcessTerminated) {
        run(file, MAKE, onProcessTerminated);
    }

    public void scheduleRebuild(@Nullable VirtualFile sourceFile) {
        if (myProject.isDisposed()) {
            return;
        }
        ORSettings settings = myProject.getService(ORSettings.class);
        if (settings == null || !settings.isBsEnabled()) {
            return;
        }

        myRebuildQueue.queue(new Update(REBUILD_UPDATE_ID) {
            @Override
            public void run() {
                if (myProject.isDisposed()) {
                    return;
                }
                VirtualFile target = sourceFile == null
                        ? null
                        : (sourceFile.isValid() ? sourceFile : sourceFile.getParent());
                ResCompiler.this.run(target, MAKE, null);
            }

            @Override
            public boolean canEat(@NotNull Update update) {
                return true;
            }
        });
    }

    @Override
    public void run(@Nullable VirtualFile sourceFile, @NotNull CliType cliType, @Nullable ORProcessTerminated<Void> onProcessTerminated) {
        LOG.debug("Run compiler");

        if (myProject.isDisposed()) {
            return;
        }

        ORSettings settings = myProject.getService(ORSettings.class);
        if (settings == null || !settings.isBsEnabled()) {
            return;
        }

        if (!myProcessStarted.compareAndSet(false, true)) {
            if (cliType == MAKE) {
                enqueuePendingBuild(sourceFile, cliType, onProcessTerminated);
                if (myProcessStarted.compareAndSet(false, true)) {
                    PendingBuild pending = myPendingBuild.getAndSet(null);
                    if (pending != null) {
                        startProcess(pending.sourceFile(), pending.cliType(), pending.onProcessTerminated());
                    } else {
                        myProcessStarted.compareAndSet(true, false);
                    }
                }
            }
            return;
        }

        startProcess(sourceFile, cliType, onProcessTerminated);
    }

    private void enqueuePendingBuild(
            @Nullable VirtualFile sourceFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated) {
        myPendingBuild.getAndUpdate(existing -> new PendingBuild(
                sourceFile,
                cliType,
                mergeCallbacks(existing == null ? null : existing.onProcessTerminated(), onProcessTerminated)));
    }

    private static @Nullable ORProcessTerminated<Void> mergeCallbacks(
            @Nullable ORProcessTerminated<Void> first,
            @Nullable ORProcessTerminated<Void> second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return value -> {
            first.run(value);
            second.run(value);
        };
    }

    private void drainPendingBuild() {
        if (myProject.isDisposed()) {
            myPendingBuild.set(null);
            return;
        }
        PendingBuild pending = myPendingBuild.getAndSet(null);
        if (pending != null) {
            run(pending.sourceFile(), pending.cliType(), pending.onProcessTerminated());
        }
    }

    private void startProcess(
            @Nullable VirtualFile sourceFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated) {
        boolean started = false;
        try {
            if (myProject.isDisposed()) {
                return;
            }
            ORSettings settings = myProject.getService(ORSettings.class);
            if (settings == null || !settings.isBsEnabled()) {
                return;
            }

            if (cliType == MAKE) {
                myRebuildQueue.cancelAllUpdates();
            }

            if (sourceFile != null && sourceFile.isValid()) {
                InsightManager insightManager = myProject.getService(InsightManager.class);
                if (insightManager != null) {
                    insightManager.downloadRincewindIfNeeded(sourceFile);
                }
            }

            VirtualFile configFile = findConfigFile(sourceFile);
            VirtualFile bin = ResPlatform.findRescriptExecutable(myProject, configFile);
            if (configFile == null || bin == null) {
                return;
            }

            ConsoleView console = getConsoleViewSafely();
            GeneralCommandLine cli = getCommandLine(bin.getPath(), (CliType.Rescript) cliType);

            VirtualFile configParent = configFile.getParent();
            if (configParent != null) {
                myActiveConfigDir = configParent;
                cli.withWorkDirectory(configParent.getPath());
            }
            cli.withEnvironment("NINJA_ANSI_FORCED", "1");
            if (!settings.isUseSuperErrors()) {
                cli.withEnvironment("BS_VSCODE", "1");
            }

            ResProcessHandler processHandler = new ResProcessHandler(cli);
            processHandler.addProcessListener(new ProcessFinishedListener(System.currentTimeMillis()));
            processHandler.addProcessListener(new ProcessListener() {
                @Override
                public void processTerminated(@NotNull ProcessEvent event) {
                    myProcessStarted.compareAndSet(true, false);
                    refreshBuildDirectory(configParent);
                    if (!myProject.isDisposed()) {
                        LOG.debug("Compilation process terminated, restart daemon code analyzer for all edited files");
                        DaemonCodeAnalyzer.getInstance(myProject).restart();
                    }
                    if (onProcessTerminated != null) {
                        onProcessTerminated.run(null);
                    }
                    drainPendingBuild();
                }
            });

            if (console != null) {
                console.attachToProcess(processHandler);
            }
            processHandler.startNotify();
            started = true;
        } catch (ExecutionException e) {
            ORNotification.notifyError("Rescript", "Execution exception", e.getMessage());
        } finally {
            if (!started) {
                myProcessStarted.compareAndSet(true, false);
            }
        }
    }

    private @Nullable VirtualFile findConfigFile(@Nullable VirtualFile sourceFile) {
        if (sourceFile != null) {
            return ResPlatform.findConfigFile(myProject, sourceFile);
        }
        return ApplicationManager.getApplication().runReadAction(
                (Computable<@Nullable VirtualFile>) () -> ResPlatform.findConfigFile(myProject, null));
    }

    private @Nullable ConsoleView getConsoleViewSafely() {
        ORToolWindowManager toolWindowManager = myProject.getService(ORToolWindowManager.class);
        if (toolWindowManager == null) {
            return null;
        }
        Application app = ApplicationManager.getApplication();
        if (app.isDispatchThread()) {
            return toolWindowManager.getConsoleView(RescriptToolWindowFactory.ID);
        }
        AtomicReference<@Nullable ConsoleView> ref = new AtomicReference<>();
        app.invokeAndWait(() -> {
            if (!myProject.isDisposed()) {
                ref.set(toolWindowManager.getConsoleView(RescriptToolWindowFactory.ID));
            }
        }, ModalityState.any());
        return ref.get();
    }

    public @Nullable VirtualFile getActiveConfigDir() {
        return myActiveConfigDir;
    }

    private static void refreshBuildDirectory(@Nullable VirtualFile configParent) {
        if (configParent == null || !configParent.isValid()) {
            return;
        }
        File libBsDir = new File(configParent.getPath(), "lib/bs");
        if (libBsDir.exists()) {
            VfsUtil.markDirtyAndRefresh(false, true, true, libBsDir);
            return;
        }
        VirtualFile libBs = configParent.findFileByRelativePath("lib/bs");
        if (libBs != null) {
            VirtualFile refreshTarget = libBs.getParent() != null ? libBs.getParent() : libBs;
            VfsUtil.markDirtyAndRefresh(false, true, true, refreshTarget);
            return;
        }
        VirtualFile libDir = configParent.findChild("lib");
        if (libDir != null) {
            VfsUtil.markDirtyAndRefresh(false, true, true, libDir);
        }
    }

    private @NotNull GeneralCommandLine getCommandLine(@NotNull String binPath, @NotNull CliType.Rescript cliType) {
        return switch (cliType) {
            case MAKE -> new GeneralCommandLine(binPath, "build");
            case CLEAN -> new GeneralCommandLine(binPath, "clean");
        };
    }

    public @NotNull Ninja readNinjaBuild(@Nullable VirtualFile contentRoot) {
        @NotNull Ninja ninja = new Ninja(null);

        if (/*m_refreshNinjaIsNeeded.get() &&*/ contentRoot != null) {
            VirtualFile ninjaFile = contentRoot.findFileByRelativePath("lib/bs/build.ninja");
            if (ninjaFile != null) {
                ninja = new Ninja(FileUtil.readFileContent(ninjaFile));
            }
        }

        return ninja;
    }

    @Override
    public boolean isConfigured(@NotNull Project project) {
        return true; // No project-level configuration
    }

    @Override
    public boolean isAvailable(@NotNull Project project) {
        return ResPlatform.findRescriptExecutable(project, null) != null
                || ResPlatform.findBscExecutable(project, null) != null;
    }

    @Override
    public boolean isAvailable() {
        return !myProcessStarted.get();
    }
}
