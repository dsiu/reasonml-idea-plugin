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
import com.reason.ide.annotations.*;
import com.reason.ide.console.*;
import com.reason.ide.console.rescript.*;
import com.reason.ide.settings.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.*;

import static com.reason.comp.CliType.Rescript.*;
import static jpsplugin.com.reason.Platform.UTF8;

@Service(Service.Level.PROJECT)
public final class ResCompiler implements ORCompiler, Disposable {
    private static final Log LOG = Log.create("compiler.rescript");
    private static final int REBUILD_DEBOUNCE_MS = 150;
    private static final String DEFAULT_REBUILD_KEY = "rescript-rebuild";

    private final Project myProject;
    private final ConcurrentHashMap<String, RootBuildState> myRootStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RebuildUpdate> myQueuedUpdates = new ConcurrentHashMap<>();
    private final Set<VirtualFile> myActiveConfigDirs = ConcurrentHashMap.newKeySet();
    private final MergingUpdateQueue myRebuildQueue;
    private volatile @Nullable VirtualFile myActiveConfigDir;

    private static final class RootBuildState {
        final AtomicBoolean running = new AtomicBoolean(false);
        final AtomicReference<@Nullable PendingBuild> pending = new AtomicReference<>();
    }

    private record PendingBuild(
            @Nullable VirtualFile sourceFile,
            @NotNull VirtualFile buildRootConfig,
            @Nullable VirtualFile originalConfigFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated,
            @Nullable Set<String> visitedPinnedRoots) {
    }

    private final class RebuildUpdate extends Update {
        private final String myKey;
        private final @Nullable VirtualFile mySourceFile;
        private final AtomicBoolean myCancelled = new AtomicBoolean(false);

        RebuildUpdate(@NotNull String key, @Nullable VirtualFile sourceFile) {
            super(key);
            myKey = key;
            mySourceFile = sourceFile;
        }

        void cancel() {
            myCancelled.set(true);
        }

        @Override
        public void run() {
            myQueuedUpdates.remove(myKey, this);
            if (myCancelled.get() || myProject.isDisposed()) {
                return;
            }
            VirtualFile target = mySourceFile == null
                    ? null
                    : (mySourceFile.isValid() ? mySourceFile : mySourceFile.getParent());
            ResCompiler.this.run(target, MAKE, null);
        }

        @Override
        public boolean canEat(@NotNull Update update) {
            return update instanceof RebuildUpdate other && myKey.equals(other.myKey);
        }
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
        myRootStates.clear();
        myQueuedUpdates.clear();
        myActiveConfigDirs.clear();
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

        VirtualFile target = sourceFile == null
                ? null
                : (sourceFile.isValid() ? sourceFile : sourceFile.getParent());
        VirtualFile buildRootConfig = ResPlatform.findBuildRootConfig(myProject, target);
        String updateKey = buildRootConfig != null ? rootKey(buildRootConfig) : DEFAULT_REBUILD_KEY;

        RebuildUpdate update = new RebuildUpdate(updateKey, sourceFile);
        myQueuedUpdates.put(updateKey, update);
        myRebuildQueue.queue(update);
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

        VirtualFile nearestConfig = findConfigFile(sourceFile);
        VirtualFile buildRootConfig = ResPlatform.findBuildRootConfig(myProject, sourceFile);
        if (buildRootConfig == null) {
            return;
        }

        runForConfig(sourceFile, buildRootConfig, nearestConfig, cliType, onProcessTerminated, null);
    }

    private void runForConfig(
            @Nullable VirtualFile sourceFile,
            @NotNull VirtualFile buildRootConfig,
            @Nullable VirtualFile originalConfigFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated,
            @Nullable Set<String> visitedPinnedRoots) {
        if (myProject.isDisposed()) {
            return;
        }

        ORSettings settings = myProject.getService(ORSettings.class);
        if (settings == null || !settings.isBsEnabled()) {
            return;
        }

        String rootKey = rootKey(buildRootConfig);
        RootBuildState state = myRootStates.computeIfAbsent(rootKey, _key -> new RootBuildState());

        if (!state.running.compareAndSet(false, true)) {
            if (cliType == MAKE) {
                enqueuePendingBuild(state, sourceFile, buildRootConfig, originalConfigFile, cliType, onProcessTerminated, visitedPinnedRoots);
                if (state.running.compareAndSet(false, true)) {
                    PendingBuild pending = state.pending.getAndSet(null);
                    if (pending != null) {
                        startProcess(
                                rootKey,
                                state,
                                pending.sourceFile(),
                                pending.buildRootConfig(),
                                pending.originalConfigFile(),
                                pending.cliType(),
                                pending.onProcessTerminated(),
                                pending.visitedPinnedRoots());
                    } else {
                        state.running.compareAndSet(true, false);
                    }
                }
            }
            return;
        }

        startProcess(rootKey, state, sourceFile, buildRootConfig, originalConfigFile, cliType, onProcessTerminated, visitedPinnedRoots);
    }

    private static @NotNull String rootKey(@NotNull VirtualFile configFile) {
        VirtualFile parent = configFile.getParent();
        return parent != null ? parent.getPath() : configFile.getPath();
    }

    private void enqueuePendingBuild(
            @NotNull RootBuildState state,
            @Nullable VirtualFile sourceFile,
            @NotNull VirtualFile buildRootConfig,
            @Nullable VirtualFile originalConfigFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated,
            @Nullable Set<String> visitedPinnedRoots) {
        state.pending.getAndUpdate(existing -> new PendingBuild(
                sourceFile,
                buildRootConfig,
                originalConfigFile,
                cliType,
                mergeCallbacks(existing == null ? null : existing.onProcessTerminated(), onProcessTerminated),
                mergeVisited(existing == null ? null : existing.visitedPinnedRoots(), visitedPinnedRoots)));
    }

    private static @Nullable Set<String> mergeVisited(@Nullable Set<String> first, @Nullable Set<String> second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        Set<String> merged = new HashSet<>(first);
        merged.addAll(second);
        return merged;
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

    private void drainPendingBuild(@NotNull String rootKey, @NotNull RootBuildState state) {
        if (myProject.isDisposed()) {
            state.pending.set(null);
            return;
        }
        PendingBuild pending = state.pending.getAndSet(null);
        if (pending != null) {
            runForConfig(
                    pending.sourceFile(),
                    pending.buildRootConfig(),
                    pending.originalConfigFile(),
                    pending.cliType(),
                    pending.onProcessTerminated(),
                    pending.visitedPinnedRoots());
        }
    }

    private void startProcess(
            @NotNull String rootKey,
            @NotNull RootBuildState state,
            @Nullable VirtualFile sourceFile,
            @NotNull VirtualFile buildRootConfig,
            @Nullable VirtualFile originalConfigFile,
            @NotNull CliType cliType,
            @Nullable ORProcessTerminated<Void> onProcessTerminated,
            @Nullable Set<String> visitedPinnedRoots) {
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
                RebuildUpdate queued = myQueuedUpdates.remove(rootKey);
                if (queued != null) {
                    queued.cancel();
                }
            }

            if (sourceFile != null && sourceFile.isValid()) {
                InsightManager insightManager = myProject.getService(InsightManager.class);
                if (insightManager != null) {
                    insightManager.downloadRincewindIfNeeded(sourceFile);
                }
            }

            VirtualFile bin = ResPlatform.findRescriptExecutable(myProject, buildRootConfig);
            if (bin == null) {
                return;
            }

            ConsoleView console = getConsoleViewSafely();
            GeneralCommandLine cli = getCommandLine(bin.getPath(), (CliType.Rescript) cliType);

            VirtualFile configParent = buildRootConfig.getParent();
            if (configParent != null) {
                myActiveConfigDir = configParent;
                myActiveConfigDirs.add(configParent);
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
                    state.running.compareAndSet(true, false);
                    refreshWorkspaceBuildDirectories(configParent);
                    if (configParent != null) {
                        ResErrorAnnotator.invalidateCompilerArgsCacheUnder(configParent.getPath());
                    }
                    if (!myProject.isDisposed()) {
                        LOG.debug("Compilation process terminated, restart daemon code analyzer for all edited files");
                        DaemonCodeAnalyzer.getInstance(myProject).restart();
                    }
                    if (onProcessTerminated != null) {
                        onProcessTerminated.run(null);
                    }
                    drainPendingBuild(rootKey, state);
                    if (cliType == MAKE && event.getExitCode() == 0 && buildRootConfig.equals(originalConfigFile)) {
                        triggerDependentPinnedBuilds(rootKey, buildRootConfig, visitedPinnedRoots);
                    }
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
                state.running.compareAndSet(true, false);
            }
        }
    }

    private void triggerDependentPinnedBuilds(
            @NotNull String currentRootKey,
            @NotNull VirtualFile changedConfigFile,
            @Nullable Set<String> visitedPinnedRoots) {
        if (myProject.isDisposed()) {
            return;
        }
        List<VirtualFile> dependents = ResPlatform.findDependentPinnedConfigs(myProject, changedConfigFile);
        if (dependents.isEmpty()) {
            return;
        }

        Set<String> visited = visitedPinnedRoots != null ? new HashSet<>(visitedPinnedRoots) : new HashSet<>();
        visited.add(currentRootKey);

        for (VirtualFile dependentConfig : dependents) {
            String depKey = rootKey(dependentConfig);
            if (visited.add(depKey)) {
                runForConfig(dependentConfig, dependentConfig, dependentConfig, MAKE, null, visited);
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

    public @NotNull Set<VirtualFile> getActiveConfigDirs() {
        return Collections.unmodifiableSet(myActiveConfigDirs);
    }

    private void refreshWorkspaceBuildDirectories(@Nullable VirtualFile buildRootDir) {
        if (buildRootDir == null || !buildRootDir.isValid()) {
            return;
        }
        Set<VirtualFile> dirsToRefresh = new LinkedHashSet<>();
        dirsToRefresh.add(buildRootDir);

        if (!myProject.isDisposed()) {
            List<VirtualFile> indexedDirs = ApplicationManager.getApplication().runReadAction((Computable<List<VirtualFile>>) () -> {
                if (DumbService.isDumb(myProject)) {
                    return Collections.emptyList();
                }
                List<VirtualFile> dirs = new ArrayList<>();
                for (VirtualFile configFile : ResPlatform.findConfigFiles(myProject)) {
                    VirtualFile configDir = configFile.getParent();
                    if (configDir != null && configDir.isValid() && VfsUtilCore.isAncestor(buildRootDir, configDir, true)) {
                        dirs.add(configDir);
                    }
                }
                return dirs;
            });
            dirsToRefresh.addAll(indexedDirs);
        }

        VirtualFile rootConfig = buildRootDir.findChild(ORConstants.RESCRIPT_CONFIG_FILENAME);
        if (rootConfig != null && !rootConfig.isDirectory()) {
            try {
                BsConfig bsConfig = BsConfigReader.read(rootConfig);
                Set<String> deps = new LinkedHashSet<>(bsConfig.getDependencies());
                deps.addAll(bsConfig.getDevDependencies());
                for (String dep : deps) {
                    if (ORConstants.RESCRIPT_RUNTIME_DEPENDENCY.equals(dep)) {
                        continue;
                    }
                    VirtualFile depDir = buildRootDir.findFileByRelativePath(ORConstants.NODE_MODULES + "/" + dep);
                    if (depDir != null && depDir.isDirectory()) {
                        VirtualFile canonical = depDir.getCanonicalFile();
                        if (canonical != null && canonical.isValid() && VfsUtilCore.isAncestor(buildRootDir, canonical, true)) {
                            dirsToRefresh.add(canonical);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
        }

        for (VirtualFile dir : dirsToRefresh) {
            refreshBuildDirectory(dir);
        }
    }

    private static void refreshBuildDirectory(@Nullable VirtualFile configParent) {
        if (configParent == null || !configParent.isValid()) {
            return;
        }
        File libBsDir = new File(configParent.getPath(), "lib/bs");
        if (libBsDir.exists()) {
            VirtualFile libBsVf = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(libBsDir.toPath());
            if (libBsVf != null) {
                VfsUtil.markDirtyAndRefresh(false, true, true, libBsVf);
            } else {
                VfsUtil.markDirtyAndRefresh(false, true, true, configParent);
            }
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
        return !hasActiveBuild();
    }

    private boolean hasActiveBuild() {
        for (RootBuildState state : myRootStates.values()) {
            if (state.running.get()) {
                return true;
            }
        }
        return false;
    }
}
