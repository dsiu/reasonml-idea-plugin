package com.reason.comp;

import com.intellij.openapi.project.*;
import com.intellij.openapi.util.*;
import com.intellij.openapi.vfs.*;
import com.reason.ide.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.util.*;

import static com.reason.comp.ORConstants.*;
import static jpsplugin.com.reason.Platform.*;

public class ORPlatform {
    private static final Log LOG = Log.create("platform");

    private ORPlatform() {
    }

    public static @Nullable VirtualFile findNodeModules(@NotNull Project project, @Nullable VirtualFile configFile) {
        if (configFile == null) {
            return null;
        }

        VirtualFile parentDir = configFile.getParent();
        VirtualFile nodeModules = parentDir == null ? null : parentDir.findFileByRelativePath(NODE_MODULES);
        if (parentDir != null && nodeModules == null) {
            // In yarn workspaces, node_modules can be in a parent directory
            nodeModules = ORFileUtils.findAncestor(project, parentDir, NODE_MODULES);
        }
        return nodeModules;
    }

    public static @Nullable VirtualFile findCompilerPathInNodeModules(@NotNull Project project, @Nullable VirtualFile configFile, @NotNull String dirName, @NotNull String binName) {
        VirtualFile nodeModules = findNodeModules(project, configFile);
        VirtualFile binRootDir = nodeModules == null ? null : nodeModules.findFileByRelativePath(dirName);
        if (nodeModules != null && binRootDir == null) {
            VirtualFile binary = nodeModules.findFileByRelativePath(".bin/" + binName);
            if (binary != null) {
                // This must be a mono-repo, only the .bin is found
                VirtualFile canonicalFile = binary.getCanonicalFile();
                if (canonicalFile != null) {
                    if (binary.is(VFileProperty.SYMLINK)) {
                        // Mac/Linux: .bin contains symlinks to real exe, must follow
                        VirtualFile canonicalDirectory = canonicalFile.getParent();
                        while (canonicalDirectory != null && !dirName.equals(canonicalDirectory.getName())) {
                            canonicalDirectory = canonicalDirectory.getParent();
                        }
                        return canonicalDirectory;
                    } else {
                        // Windows: no symlinks, only bat files
                        VirtualFile nodModules = ORFileUtils.findAncestor(project, nodeModules.getParent(), NODE_MODULES);
                        return nodModules == null ? null : nodeModules.findFileByRelativePath(dirName);
                    }
                }
            }
        }

        return binRootDir != null && binRootDir.isDirectory() ? binRootDir : null;
    }

    public static @Nullable VirtualFile findBinary(@NotNull VirtualFile binDir, @NotNull String exeName) {
        return findBinary(binDir, exeName, getOsPrefix(), getArch());
    }

    @VisibleForTesting
    public static @Nullable VirtualFile findBinary(@NotNull VirtualFile binDir, @NotNull String exeName, @Nullable String os, @Nullable String arch) {
        if (os == null) {
            LOG.warn("Unable to determine OS prefix");
            return null;
        }

        VirtualFile executable = null;

        // first, try arch-qualified legacy directory (e.g. darwinarm64/bsc.exe, linuxarm64/bsc.exe)
        if ("arm64".equals(arch)) {
            executable = binDir.findFileByRelativePath(os + arch + "/" + exeName + WINDOWS_EXECUTABLE_SUFFIX);
        }
        if (executable == null) {
            // next, try platform-specific binary (with or without .exe suffix)
            executable = binDir.findFileByRelativePath(os + "/" + exeName + WINDOWS_EXECUTABLE_SUFFIX);
        }
        if (executable == null) {
            executable = binDir.findFileByRelativePath(os + "/" + exeName);
        }
        if (executable == null) {
            // next, try platform-agnostic wrappers
            executable = binDir.findFileByRelativePath(exeName + getOsBinaryWrapperExtension(os));
        }
        if (executable == null) {
            // last, try old locations of binary
            executable = binDir.findFileByRelativePath("bin/" + exeName + WINDOWS_EXECUTABLE_SUFFIX);
            if (executable == null) {
                executable = binDir.findFileByRelativePath("lib/" + exeName + WINDOWS_EXECUTABLE_SUFFIX);
            }
        }

        return executable;
    }

    public static @Nullable String getRescriptPlatformPackage() {
        return getRescriptPlatformPackage(getOsPrefix(), getArch());
    }

    @VisibleForTesting
    public static @Nullable String getRescriptPlatformPackage(@Nullable String os, @Nullable String arch) {
        if (os == null || arch == null) {
            return null;
        }
        String key = os + "-" + arch;
        return switch (key) {
            case "darwin-arm64", "darwin-x64", "linux-arm64", "linux-x64", "win32-x64" -> "@rescript/" + key;
            default -> null;
        };
    }

    @VisibleForTesting
    public static @NotNull String getOsBinaryWrapperExtension() {
        return getOsBinaryWrapperExtension(getOsPrefix());
    }

    @VisibleForTesting
    public static @NotNull String getOsBinaryWrapperExtension(@Nullable String os) {
        return "win32".equals(os) ? ".cmd" : "";
    }

    @VisibleForTesting
    public static @Nullable String getOsPrefix() {
        if (SystemInfo.isWindows) {
            return "win32";
        }
        if (SystemInfo.isLinux) {
            return "linux";
        }
        if (SystemInfo.isMac) {
            return "darwin";
        }
        return null;
    }

    @VisibleForTesting
    public static @Nullable String getArch() {
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if ("aarch64".equals(arch) || "arm64".equals(arch)) {
            return "arm64";
        }
        if ("x86_64".equals(arch) || "amd64".equals(arch) || "x64".equals(arch)) {
            return "x64";
        }
        return null;
    }
}
