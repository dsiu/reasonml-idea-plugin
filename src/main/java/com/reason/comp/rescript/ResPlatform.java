package com.reason.comp.rescript;

import com.intellij.openapi.project.*;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.*;
import com.intellij.psi.search.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.ide.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.util.*;

import static com.reason.comp.ORConstants.*;
import static jpsplugin.com.reason.Platform.WINDOWS_EXECUTABLE_SUFFIX;

public class ResPlatform {
    private static final Log LOG = Log.create("rescript.platform");
    private static final String RESCRIPT_SCOPE_DIR = "@rescript";

    private ResPlatform() {
    }

    public static @NotNull List<VirtualFile> findConfigFiles(@NotNull Project project) {
        GlobalSearchScope scope = GlobalSearchScope.projectScope(project);

        Collection<VirtualFile> configs = new ArrayList<>(FilenameIndex.getVirtualFilesByName(RESCRIPT_CONFIG_FILENAME, scope));
        configs.addAll(FilenameIndex.getVirtualFilesByName(BS_CONFIG_FILENAME, scope));

        List<VirtualFile> validConfigs = configs.stream()
                .filter(configFile -> hasRescriptInstallation(project, configFile))
                .sorted(ORFileUtils.FILE_DEPTH_COMPARATOR)
                .toList();

        if (LOG.isDebugEnabled()) {
            LOG.debug("Valid configs for project=\"" + project.getName() + "\": [" + Joiner.join(",", validConfigs) + "]");
        }

        return validConfigs;
    }

    private static boolean hasRescriptInstallation(@NotNull Project project, @NotNull VirtualFile configFile) {
        return findExecutableForConfig(project, configFile, RESCRIPT_EXE_NAME) != null
                || findExecutableForConfig(project, configFile, BSC_EXE_NAME) != null;
    }

    static @Nullable VirtualFile findConfigFile(@NotNull Project project, @Nullable VirtualFile sourceFile) {
        return sourceFile != null
                ? ORFileUtils.findOneOfAncestor(project, sourceFile, RESCRIPT_CONFIG_FILENAME, BS_CONFIG_FILENAME)
                : findConfigFiles(project).stream().findFirst().orElse(null);
    }

    public static @Nullable VirtualFile findBscExecutable(@NotNull Project project, @Nullable VirtualFile sourceFile) {
        VirtualFile configFile = findConfigFile(project, sourceFile);
        return findExecutableForConfig(project, configFile, BSC_EXE_NAME);
    }

    public static @Nullable VirtualFile findRescriptExecutable(@NotNull Project project, @Nullable VirtualFile sourceFile) {
        VirtualFile configFile = findConfigFile(project, sourceFile);
        return findExecutableForConfig(project, configFile, RESCRIPT_EXE_NAME);
    }

    @VisibleForTesting
    static @Nullable VirtualFile findExecutableForConfig(@NotNull Project project, @Nullable VirtualFile configFile, @NotNull String exeName) {
        return findExecutableForConfig(project, configFile, exeName, ORPlatform.getOsPrefix(), ORPlatform.getArch());
    }

    @VisibleForTesting
    static @Nullable VirtualFile findExecutableForConfig(
            @NotNull Project project,
            @Nullable VirtualFile configFile,
            @NotNull String exeName,
            @Nullable String os,
            @Nullable String arch) {
        if (configFile == null) {
            return null;
        }

        String basePath = project.getBasePath();
        VirtualFile searchDir = configFile.getParent();
        while (searchDir != null) {
            VirtualFile nodeModules = searchDir.findChild(NODE_MODULES);
            if (nodeModules != null && nodeModules.isDirectory()) {
                VirtualFile binary = findRescriptBinaryInNodeModules(nodeModules, configFile, exeName, os, arch);
                if (binary != null) {
                    return binary;
                }
            }

            if (searchDir.getPath().equals(basePath)) {
                break;
            }
            searchDir = searchDir.getParent();
        }

        return null;
    }

    @VisibleForTesting
    static @Nullable VirtualFile findRescriptBinaryInNodeModules(
            @NotNull VirtualFile nodeModules,
            @Nullable VirtualFile configFile,
            @NotNull String exeName,
            @Nullable String os,
            @Nullable String arch) {
        // 1. Prefer ReScript v12 native binary: node_modules/@rescript/<os>-<arch>/bin/<exeName>.exe
        String platformPkg = ORPlatform.getRescriptPlatformPackage(os, arch);
        if (platformPkg != null) {
            VirtualFile nativeBin = nodeModules.findFileByRelativePath(platformPkg + "/bin/" + exeName + WINDOWS_EXECUTABLE_SUFFIX);
            if (nativeBin != null && !nativeBin.isDirectory()) {
                return nativeBin;
            }
        }

        // 2. Fallback to node_modules/.bin/<exeName>[.cmd]
        String wrapperExt = ORPlatform.getOsBinaryWrapperExtension(os);
        VirtualFile dotBin = nodeModules.findFileByRelativePath(".bin/" + exeName + wrapperExt);
        if (dotBin == null && !wrapperExt.isEmpty()) {
            dotBin = nodeModules.findFileByRelativePath(".bin/" + exeName);
        }
        if (dotBin != null && !dotBin.isDirectory() && isRescriptDotBin(nodeModules, configFile, exeName, dotBin)) {
            return dotBin;
        }

        // 3. Legacy fallback to node_modules/rescript/<os>/<exeName>[.exe] (v9 to v11)
        VirtualFile rescriptDir = nodeModules.findFileByRelativePath(RESCRIPT_DIR);
        if (rescriptDir != null && rescriptDir.isDirectory()) {
            VirtualFile legacyBin = ORPlatform.findBinary(rescriptDir, exeName, os, arch);
            if (legacyBin != null && !legacyBin.isDirectory()) {
                return legacyBin;
            }
        }

        return null;
    }

    private static boolean isRescriptDotBin(
            @NotNull VirtualFile nodeModules,
            @Nullable VirtualFile configFile,
            @NotNull String exeName,
            @NotNull VirtualFile dotBin) {
        if (RESCRIPT_EXE_NAME.equals(exeName)) {
            return true;
        }

        // Avoid claiming BuckleScript's node_modules/.bin/bsc on bsconfig.json projects
        if (dotBin.is(VFileProperty.SYMLINK)) {
            VirtualFile canonical = dotBin.getCanonicalFile();
            if (canonical != null && canonical.getPath().contains("/" + BS_DIR + "/")) {
                return false;
            }
        }

        return (configFile != null && RESCRIPT_CONFIG_FILENAME.equals(configFile.getName()))
                || nodeModules.findFileByRelativePath(RESCRIPT_DIR) != null
                || nodeModules.findFileByRelativePath(RESCRIPT_SCOPE_DIR) != null
                || nodeModules.findFileByRelativePath(".bin/" + RESCRIPT_EXE_NAME) != null
                || nodeModules.findFileByRelativePath(".bin/" + RESCRIPT_EXE_NAME + ".cmd") != null;
    }

    public static @Nullable VirtualFile findRefmtExecutable(@NotNull Project project, @NotNull VirtualFile sourceFile) {
        VirtualFile configFile = ORFileUtils.findOneOfAncestor(project, sourceFile, RESCRIPT_CONFIG_FILENAME, BS_CONFIG_FILENAME);
        VirtualFile binDir = ORPlatform.findCompilerPathInNodeModules(project, configFile, RESCRIPT_DIR, BSC_EXE_NAME);
        return binDir != null ? ORPlatform.findBinary(binDir, REFMT_EXE_NAME) : null;
    }

    public static boolean isDevSource(@NotNull VirtualFile sourceFile, @NotNull VirtualFile contentRoot, @NotNull BsConfig config) {
        for (String devSource : config.getDevSources()) {
            VirtualFile devFile = contentRoot.findFileByRelativePath(devSource);
            if (devFile != null && FileUtil.isAncestor(devFile.getPath(), sourceFile.getPath(), true)) {
                return true;
            }
        }
        return false;
    }
}
