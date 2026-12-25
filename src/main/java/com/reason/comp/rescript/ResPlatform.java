package com.reason.comp.rescript;

import com.intellij.openapi.application.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.util.*;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.*;
import com.intellij.psi.search.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.ide.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

import static com.reason.comp.ORConstants.*;
import static jpsplugin.com.reason.Platform.WINDOWS_EXECUTABLE_SUFFIX;

public class ResPlatform {
    private static final Log LOG = Log.create("rescript.platform");
    private static final String RESCRIPT_SCOPE_DIR = "@rescript";
    private static final ConcurrentMap<String, CachedV12Check> V12_VERSION_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, CachedBsConfig> CONFIG_CACHE = new ConcurrentHashMap<>();

    private record CachedV12Check(long timeStamp, long length, boolean isV12) {
        boolean matches(@NotNull VirtualFile file) {
            return timeStamp == file.getTimeStamp() && length == file.getLength();
        }
    }

    private record CachedBsConfig(long modStamp, long timeStamp, @NotNull BsConfig config) {
        boolean matches(@NotNull VirtualFile file) {
            return modStamp == file.getModificationStamp() && timeStamp == file.getTimeStamp();
        }
    }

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

    public static @Nullable VirtualFile findBuildRootConfig(@NotNull Project project, @Nullable VirtualFile sourceFile) {
        VirtualFile nearestConfig = sourceFile != null
                ? findConfigFile(project, sourceFile)
                : ApplicationManager.getApplication().runReadAction((Computable<@Nullable VirtualFile>) () -> findConfigFile(project, null));
        if (nearestConfig == null) {
            return null;
        }
        if (!isV12Rescript(project, nearestConfig)) {
            return nearestConfig;
        }

        VirtualFile nearestDir = nearestConfig.getParent();
        String basePath = project.getBasePath();
        if (nearestDir == null || nearestDir.getPath().equals(basePath)) {
            return nearestConfig;
        }

        VirtualFile buildRoot = nearestConfig;
        VirtualFile searchDir = nearestDir.getParent();
        while (searchDir != null) {
            VirtualFile ancestorConfig = searchDir.findChild(RESCRIPT_CONFIG_FILENAME);
            if (ancestorConfig != null && !ancestorConfig.isDirectory()
                    && isMonorepoRootConfig(project, ancestorConfig, searchDir, nearestConfig)) {
                buildRoot = ancestorConfig;
            }
            if (searchDir.getPath().equals(basePath)) {
                break;
            }
            searchDir = searchDir.getParent();
        }

        return buildRoot;
    }

    public static @NotNull List<VirtualFile> findDependentPinnedConfigs(@NotNull Project project, @NotNull VirtualFile changedConfigFile) {
        BsConfig changedConfig = readConfigCached(changedConfigFile);
        if (changedConfig == null) {
            return Collections.emptyList();
        }
        String pkgName = changedConfig.getName();
        if (pkgName.isEmpty()) {
            return Collections.emptyList();
        }

        List<VirtualFile> allConfigs = ApplicationManager.getApplication().runReadAction(
                (Computable<List<VirtualFile>>) () -> DumbService.isDumb(project) ? Collections.emptyList() : findConfigFiles(project));
        if (allConfigs.isEmpty()) {
            return Collections.emptyList();
        }

        List<VirtualFile> dependents = new ArrayList<>();
        for (VirtualFile candidate : allConfigs) {
            if (candidate.equals(changedConfigFile)) {
                continue;
            }
            BsConfig candidateConfig = readConfigCached(candidate);
            if (candidateConfig != null && candidateConfig.getPinnedDependencies().contains(pkgName)) {
                dependents.add(candidate);
            }
        }
        return dependents;
    }

    @VisibleForTesting
    static boolean isV12Rescript(@NotNull Project project, @NotNull VirtualFile configFile) {
        VirtualFile bin = findExecutableForConfig(project, configFile, RESCRIPT_EXE_NAME);
        if (bin == null) {
            return false;
        }
        if (isNativeV12Binary(bin)) {
            return true;
        }

        String path = bin.getPath();
        CachedV12Check cached = V12_VERSION_CACHE.get(path);
        if (cached != null && cached.matches(bin)) {
            return cached.isV12();
        }

        boolean isV12 = false;
        if (bin.isInLocalFileSystem()) {
            try {
                String version = ResCompiler.readVersionOutput(path, "-V");
                isV12 = version != null && version.startsWith("rescript 12.");
            } catch (IOException ignored) {
                isV12 = false;
            }
        }

        V12_VERSION_CACHE.put(path, new CachedV12Check(bin.getTimeStamp(), bin.getLength(), isV12));
        return isV12;
    }

    private static boolean isNativeV12Binary(@NotNull VirtualFile binary) {
        VirtualFile binDir = binary.getParent();
        VirtualFile platformDir = binDir != null ? binDir.getParent() : null;
        VirtualFile scopeDir = platformDir != null ? platformDir.getParent() : null;
        return binDir != null && "bin".equals(binDir.getName())
                && scopeDir != null && RESCRIPT_SCOPE_DIR.equals(scopeDir.getName());
    }

    private static boolean isMonorepoRootConfig(
            @NotNull Project project,
            @NotNull VirtualFile ancestorConfig,
            @NotNull VirtualFile ancestorDir,
            @NotNull VirtualFile childConfig) {
        BsConfig ancestorBs = readConfigCached(ancestorConfig);
        BsConfig childBs = readConfigCached(childConfig);
        if (ancestorBs == null) {
            return false;
        }
        String childName = childBs != null ? childBs.getName() : "";
        if (!childName.isEmpty()
                && (ancestorBs.getDependencies().contains(childName)
                || ancestorBs.getDevDependencies().contains(childName))) {
            return true;
        }

        Set<String> deps = new HashSet<>(ancestorBs.getDependencies());
        deps.addAll(ancestorBs.getDevDependencies());
        deps.remove(RESCRIPT_RUNTIME_DEPENDENCY);
        if (deps.isEmpty()) {
            return false;
        }

        for (String dep : deps) {
            VirtualFile depDir = ancestorDir.findFileByRelativePath(NODE_MODULES + "/" + dep);
            if (depDir != null && depDir.isDirectory()) {
                VirtualFile canonicalDep = depDir.getCanonicalFile();
                if (canonicalDep != null
                        && VfsUtilCore.isAncestor(ancestorDir, canonicalDep, true)
                        && canonicalDep.findChild(RESCRIPT_CONFIG_FILENAME) != null) {
                    return true;
                }
            }
        }

        List<VirtualFile> projectConfigs = ApplicationManager.getApplication().runReadAction(
                (Computable<List<VirtualFile>>) () -> DumbService.isDumb(project) ? Collections.emptyList() : findConfigFiles(project));
        for (VirtualFile config : projectConfigs) {
            if (config.equals(ancestorConfig)) {
                continue;
            }
            VirtualFile configDir = config.getParent();
            if (configDir != null && VfsUtilCore.isAncestor(ancestorDir, configDir, true)) {
                BsConfig pkgConfig = readConfigCached(config);
                String pkgName = pkgConfig != null ? pkgConfig.getName() : "";
                if (!pkgName.isEmpty() && deps.contains(pkgName)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static @Nullable BsConfig readConfigCached(@NotNull VirtualFile configFile) {
        String path = configFile.getPath();
        CachedBsConfig cached = CONFIG_CACHE.get(path);
        if (cached != null && cached.matches(configFile)) {
            return cached.config();
        }
        try {
            BsConfig config = BsConfigReader.read(configFile);
            CONFIG_CACHE.put(path, new CachedBsConfig(configFile.getModificationStamp(), configFile.getTimeStamp(), config));
            return config;
        } catch (RuntimeException e) {
            LOG.debug("Skipping unreadable config " + path + ": " + e.getMessage());
            return null;
        }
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
