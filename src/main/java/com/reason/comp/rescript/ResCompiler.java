package com.reason.comp.rescript;

import com.intellij.codeInsight.daemon.*;
import com.intellij.execution.*;
import com.intellij.execution.configurations.*;
import com.intellij.execution.process.*;
import com.intellij.execution.ui.*;
import com.intellij.openapi.components.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.vfs.*;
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
public final class ResCompiler implements ORCompiler {
    private static final Log LOG = Log.create("compiler.rescript");

    private final Project myProject;
    private final AtomicBoolean myProcessStarted = new AtomicBoolean(false);
    private volatile @Nullable VirtualFile myActiveConfigDir;

    private ResCompiler(@NotNull Project project) {
        myProject = project;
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

    @Override
    public void run(@Nullable VirtualFile sourceFile, @NotNull CliType cliType, @Nullable ORProcessTerminated<Void> onProcessTerminated) {
        LOG.debug("Run compiler");

        ORSettings settings = myProject.getService(ORSettings.class);
        if (settings.isBsEnabled()) {
            if (sourceFile != null) {
                myProject.getService(InsightManager.class).downloadRincewindIfNeeded(sourceFile);
            }

            VirtualFile configFile = ResPlatform.findConfigFile(myProject, sourceFile);
            VirtualFile bin = ResPlatform.findRescriptExecutable(myProject, configFile);

            ConsoleView console = myProject.getService(ORToolWindowManager.class).getConsoleView(RescriptToolWindowFactory.ID);

            if (configFile != null && bin != null) {
                try {
                    if (myProcessStarted.compareAndSet(false, true)) {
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
                            }
                        });

                        if (console != null) {
                            console.attachToProcess(processHandler);
                        }
                        processHandler.startNotify();
                    }
                } catch (ExecutionException e) {
                    ORNotification.notifyError("Rescript", "Execution exception", e.getMessage());
                    myProcessStarted.compareAndSet(true, false);
                }
            }
        }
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
