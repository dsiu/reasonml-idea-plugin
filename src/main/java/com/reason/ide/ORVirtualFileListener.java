package com.reason.ide;

import com.intellij.openapi.application.*;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.module.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.roots.*;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.*;
import com.intellij.openapi.vfs.newvfs.events.*;
import com.reason.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.comp.esy.*;
import com.reason.comp.rescript.*;
import com.reason.hints.*;
import com.reason.ide.console.*;
import com.reason.ide.settings.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.util.*;

import static com.reason.comp.ORConstants.*;

/**
 * Listener that detects all modifications on files.
 * This class receives events from all projects.
 */
class ORVirtualFileListener implements AsyncFileListener {
    private static final Log LOG = Log.create("VFSListener");

    @Override
    public @Nullable ChangeApplier prepareChange(@NotNull List<? extends VFileEvent> events) {
        return ORChangeApplier.apply(events);
    }

    private static class ORChangeApplier implements ChangeApplier {
        private final @NotNull List<? extends VFileEvent> m_events;

        private ORChangeApplier(@NotNull List<? extends VFileEvent> events) {
            m_events = events;
        }

        public static @NotNull ChangeApplier apply(@NotNull List<? extends VFileEvent> events) {
            return new ORChangeApplier(events);
        }

        @Override
        public void afterVfsChange() {
            m_events.forEach(ORChangeApplier::handleEvent);
        }

        private static <E extends VFileEvent> void handleEvent(@NotNull E event) {
            if (event instanceof VFileContentChangeEvent contentChangeEvent) {
                handleFileContentChangeEvent(contentChangeEvent);
                showHideToolWindowsForConfigurationFiles(event);
                maybeScheduleRescriptRebuild(contentChangeEvent.getFile(), null);
            } else if (event instanceof VFileCreateEvent || event instanceof VFileDeleteEvent || event instanceof VFileMoveEvent) {
                showHideToolWindowsForConfigurationFiles(event);
                VirtualFile file = event.getFile();
                if (file != null) {
                    maybeScheduleRescriptRebuild(file, null);
                }
            } else if (event instanceof VFilePropertyChangeEvent propEvent && propEvent.isRename()) {
                showHideToolWindowsForConfigurationFiles(event);
                String oldName = propEvent.getOldValue() instanceof String s ? s : null;
                maybeScheduleRescriptRebuild(propEvent.getFile(), oldName);
            }
        }

        private static void maybeScheduleRescriptRebuild(@NotNull VirtualFile file, @Nullable String previousName) {
            if (!isRescriptRebuildTrigger(file, previousName)) {
                return;
            }
            VirtualFile lookupFile = file.isValid() ? file : file.getParent();
            if (lookupFile == null || !lookupFile.isValid()) {
                return;
            }

            for (Project project : ProjectManager.getInstance().getOpenProjects()) {
                if (project.isDisposed()) {
                    continue;
                }
                ORSettings settings = project.getService(ORSettings.class);
                if (settings == null || !settings.isBsEnabled()) {
                    continue;
                }
                if (!isFileInProject(project, lookupFile)) {
                    continue;
                }
                if (hasRescriptCompiler(project, lookupFile)) {
                    ResCompiler resCompiler = project.getService(ResCompiler.class);
                    if (resCompiler != null) {
                        resCompiler.scheduleRebuild(lookupFile);
                    }
                }
            }
        }

        private static boolean isRescriptRebuildTrigger(@NotNull VirtualFile file, @Nullable String previousName) {
            if (file.isDirectory()) {
                return false;
            }
            String path = file.getPath();
            if (path.contains("/" + NODE_MODULES + "/") || path.contains("/lib/bs/")) {
                return false;
            }
            return isRescriptFileName(file.getName()) || (previousName != null && isRescriptFileName(previousName));
        }

        private static boolean isRescriptFileName(@NotNull String name) {
            return name.endsWith(".res") || name.endsWith(".resi") || RESCRIPT_CONFIG_FILENAME.equals(name);
        }

        private static boolean isFileInProject(@NotNull Project project, @NotNull VirtualFile lookupFile) {
            if (ProjectFileIndex.getInstance(project).isInContent(lookupFile)) {
                return true;
            }
            String basePath = project.getBasePath();
            return basePath != null && FileUtil.isAncestor(basePath, lookupFile.getPath(), false);
        }

        private static boolean hasRescriptCompiler(@NotNull Project project, @NotNull VirtualFile lookupFile) {
            if (!lookupFile.isDirectory() && FileHelper.isCompilable(lookupFile.getFileType())) {
                ORCompilerManager compilerManager = project.getService(ORCompilerManager.class);
                if (compilerManager != null) {
                    return compilerManager.getCompiler(lookupFile) instanceof ResResolvedCompiler;
                }
            }
            return ResPlatform.findRescriptExecutable(project, lookupFile) != null;
        }

        private static <E extends VFileEvent> void showHideToolWindowsForConfigurationFiles(@NotNull E event) {
            VirtualFile modifiedFile = event.getFile();
            if (modifiedFile == null) {
                return;
            }

            String fileName = modifiedFile.getName();
            boolean potentialToolWindowUpdate = NODE_MODULES.equals(fileName) || RESCRIPT_DIR.equals(fileName) || BS_DIR.equals(fileName)
                    || FileHelper.isCompilerConfigJson(modifiedFile) || EsyPackageJson.isEsyPackageJson(modifiedFile);

            if (potentialToolWindowUpdate) {
                LOG.info("Update tool windows visibility");
                for (Project project : ProjectManager.getInstance().getOpenProjects()) {
                    ORToolWindowManager toolWindowManager = project.getService(ORToolWindowManager.class);
                    ApplicationManager.getApplication().invokeLater(toolWindowManager::shouldShowToolWindows);
                }
            }
        }

        private static void handleFileContentChangeEvent(@NotNull VFileContentChangeEvent event) {
            VirtualFile file = event.getFile();

            if (FileHelper.isCompilerConfigJson(file)) {
                handleCompilerConfigContentChange(file);
            } else if (FileHelper.isNinja(file)) {
                LOG.debug("Refresh ninja build", file);
                for (Project project : ProjectManager.getInstance().getOpenProjects()) {
                    project.getService(BsCompiler.class).refreshNinjaBuild();
                }
            }
        }

        private static void handleCompilerConfigContentChange(@NotNull VirtualFile compilerConfigFile) {
            LOG.debug("CompilerConfig content change", compilerConfigFile);

            for (Project project : ProjectManager.getInstance().getOpenProjects()) {
                project.getService(ORCompilerConfigManager.class).refresh(compilerConfigFile);
                Module module = ModuleUtil.findModuleForFile(compilerConfigFile, project);
                if (module != null) {
                    project.getService(InsightManager.class).downloadRincewindIfNeeded(compilerConfigFile);
                }
            }
        }
    }
}
