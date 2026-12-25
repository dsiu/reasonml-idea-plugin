package com.reason.ide.js;

import com.intellij.lang.javascript.library.*;
import com.intellij.openapi.*;
import com.intellij.openapi.application.*;
import com.intellij.openapi.command.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.startup.*;
import com.intellij.openapi.util.*;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.pointers.*;
import com.intellij.util.concurrency.*;
import com.intellij.webcore.libraries.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.comp.rescript.*;
import jpsplugin.com.reason.*;
import kotlin.*;
import kotlin.coroutines.*;
import org.jetbrains.annotations.*;

import java.util.*;

import static com.intellij.openapi.vfs.VirtualFile.*;
import static com.intellij.util.ArrayUtilRt.*;
import static com.intellij.webcore.libraries.ScriptingLibraryModel.LibraryLevel.*;

public class ORJsLibraryManager implements ProjectActivity, DumbAware {
    private static final Log LOG = Log.create("activity.js.lib");
    private static final String LIB_NAME = "Bucklescript";

    @Override
    public @Nullable Object execute(@NotNull Project project, @NotNull Continuation<? super Unit> continuation) {
        DumbService.getInstance(project).smartInvokeLater(() -> runActivityLater(project));
        return null;
    }

    private void runActivityLater(@NotNull Project project) {
        LOG.info("run Js library manager");

        ReadAction.nonBlocking(() -> findConfigFiles(project))
                .finishOnUiThread(ModalityState.defaultModalityState(), configFiles -> {
                    if (!configFiles.isEmpty()) {
                        Set<VirtualFile> sources = new LinkedHashSet<>();
                        Set<VirtualFile> visitedConfigs = new HashSet<>();
                        for (VirtualFile configFile : configFiles) {
                            LOG.debug("config file", configFile);
                            VirtualFile parent = configFile.getParent();
                            if (parent != null) {
                                String baseDir = "file://" + parent.getPath() + "/node_modules/";
                                sources.addAll(readConfigDependencies(project, baseDir, configFile, visitedConfigs));
                            }
                        }

                        JSLibraryManager jsLibraryManager = JSLibraryManager.getInstance(project);

                        ScriptingLibraryModel bucklescriptModel = jsLibraryManager.getLibraryByName(LIB_NAME);
                        if (bucklescriptModel == null) {
                            LOG.debug("Creating js library", LIB_NAME);
                            jsLibraryManager.createLibrary(
                                    LIB_NAME,
                                    sources.toArray(new VirtualFile[0]),
                                    EMPTY_ARRAY,
                                    EMPTY_STRING_ARRAY,
                                    PROJECT,
                                    true);
                        } else {
                            LOG.debug("Updating js library", LIB_NAME);
                            jsLibraryManager.updateLibrary(
                                    LIB_NAME,
                                    LIB_NAME,
                                    sources.toArray(new VirtualFile[0]),
                                    EMPTY_ARRAY,
                                    EMPTY_STRING_ARRAY);
                        }

                        WriteCommandAction.runWriteCommandAction(project, () -> jsLibraryManager.commitChanges(RootsChangeRescanningInfo.TOTAL_RESCAN));
                    }
                })
                .submit(AppExecutorUtil.getAppExecutorService());
    }

    @VisibleForTesting
    static @NotNull List<VirtualFile> findConfigFiles(@NotNull Project project) {
        LinkedHashSet<VirtualFile> configs = new LinkedHashSet<>(ResPlatform.findConfigFiles(project));
        configs.addAll(BsPlatform.findConfigFiles(project));
        return new ArrayList<>(configs);
    }

    @VisibleForTesting
    static @Nullable VirtualFile findDepConfigFile(@NotNull VirtualFile dirFile) {
        VirtualFile configFile = dirFile.findChild(ORConstants.RESCRIPT_CONFIG_FILENAME);
        if (configFile == null) {
            configFile = dirFile.findChild(ORConstants.BS_CONFIG_FILENAME);
        }
        return configFile;
    }

    @VisibleForTesting
    static @Nullable VirtualFile findDependencyDir(
            @NotNull Project project,
            @NotNull VirtualFile configFile,
            @NotNull String dependency) {
        String basePath = project.getBasePath();
        VirtualFile searchDir = configFile.getParent();
        Set<VirtualFile> visitedDirs = new HashSet<>();
        while (searchDir != null && visitedDirs.add(searchDir)) {
            VirtualFile nodeModules = searchDir.findChild(ORConstants.NODE_MODULES);
            if (nodeModules != null && nodeModules.isDirectory()) {
                VirtualFile depDir = nodeModules.findFileByRelativePath(dependency);
                if (depDir != null && depDir.isDirectory()) {
                    return depDir;
                }
            }

            if (basePath != null && searchDir.getPath().equals(basePath)) {
                break;
            }
            searchDir = searchDir.getParent();
        }
        return null;
    }

    @VisibleForTesting
    @NotNull List<VirtualFile> readConfigDependencies(
            @NotNull Project project,
            @NotNull String nodeModulesDir,
            @NotNull VirtualFile configFile,
            @NotNull Set<VirtualFile> visitedConfigs) {
        VirtualFile canonicalConfig = configFile.getCanonicalFile();
        VirtualFile visitKey = canonicalConfig != null ? canonicalConfig : configFile;
        if (!visitedConfigs.add(visitKey)) {
            return Collections.emptyList();
        }

        LOG.debug("Read deps from", configFile);

        Set<VirtualFile> result = new LinkedHashSet<>();
        VirtualFilePointerManager vFilePointerManager = VirtualFilePointerManager.getInstance();
        BsConfig bsConfig = BsConfigReader.read(configFile);
        Set<String> dependencies = new LinkedHashSet<>(bsConfig.getDependencies());
        dependencies.addAll(bsConfig.getPinnedDependencies());

        JSLibraryManager jsLibraryManager = JSLibraryManager.getInstance(project);
        Disposable disposable = Disposer.newDisposable(jsLibraryManager, "ORJsLibraryManager");
        try {
            for (String dependency : dependencies) {
                VirtualFile resolvedDepDir = findDependencyDir(project, configFile, dependency);
                String depDirUrl = resolvedDepDir != null ? resolvedDepDir.getUrl() : nodeModulesDir + dependency;
                VirtualFilePointer dirPointer = vFilePointerManager.create(depDirUrl, disposable,
                        new VirtualFilePointerListener() {
                            @Override
                            public void validityChanged(@NotNull VirtualFilePointer[] pointers) {
                                if (LOG.isDebugEnabled()) {
                                    LOG.debug("validity changed for " + pointers[0]);
                                }
                                ScriptingLibraryModel bucklescriptModel = jsLibraryManager.getLibraryByName(LIB_NAME);
                                if (bucklescriptModel != null) {
                                    Set<VirtualFile> changedSources = new LinkedHashSet<>(bucklescriptModel.getSourceFiles());
                                    if (pointers[0].isValid()) {
                                        VirtualFile dirFile = pointers[0].getFile();
                                        if (dirFile != null) {
                                            changedSources.add(dirFile);
                                            VirtualFile depConfigFile = findDepConfigFile(dirFile);
                                            if (depConfigFile != null) {
                                                changedSources.addAll(readConfigDependencies(project, nodeModulesDir, depConfigFile, new HashSet<>()));
                                            }
                                        }
                                        jsLibraryManager.updateLibrary(
                                                LIB_NAME,
                                                LIB_NAME,
                                                changedSources.toArray(new VirtualFile[0]),
                                                EMPTY_ARRAY,
                                                EMPTY_STRING_ARRAY);
                                        WriteCommandAction.runWriteCommandAction(project, () -> jsLibraryManager.commitChanges(RootsChangeRescanningInfo.TOTAL_RESCAN));
                                    }
                                }
                            }
                        });

                VirtualFile dirFile = dirPointer.getFile();
                if (dirFile != null) {
                    result.add(dirFile);

                    if (dirFile.isValid()) {
                        VirtualFile depConfigFile = findDepConfigFile(dirFile);
                        if (depConfigFile != null) {
                            result.addAll(readConfigDependencies(project, nodeModulesDir, depConfigFile, visitedConfigs));
                        }
                    }
                }
            }
        } finally {
            Disposer.dispose(disposable);
        }

        return new ArrayList<>(result);
    }
}
