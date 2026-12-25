package com.reason.ide.annotations;

import com.google.gson.*;
import com.intellij.execution.process.*;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.vfs.*;
import com.intellij.psi.*;
import com.reason.comp.*;
import com.reason.comp.bs.*;
import com.reason.comp.rescript.*;
import com.reason.ide.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

import static com.reason.ide.annotations.ORErrorAnnotator.*;
import static java.util.Collections.*;
import static jpsplugin.com.reason.Platform.UTF8;

public class ResErrorAnnotator {
    protected static final Log LOG = Log.create("annotator.rescript");

    private static final String COMPILER_INFO_JSON = "compiler-info.json";
    private static final String BUILD_NINJA = "build.ninja";
    private static final ConcurrentMap<CompilerArgsCacheKey, CachedCompilerArgs> COMPILER_ARGS_CACHE = new ConcurrentHashMap<>();

    private record CompilerArgsCacheKey(@NotNull String contentRootPath, @NotNull String relativePath) {
    }

    private record CachedCompilerArgs(
            long configModStamp,
            long configTimeStamp,
            long compilerInfoModStamp,
            long compilerInfoTimeStamp,
            @NotNull List<String> args) {
        boolean matches(long configModStamp, long configTimeStamp, long compilerInfoModStamp, long compilerInfoTimeStamp) {
            return this.configModStamp == configModStamp
                    && this.configTimeStamp == configTimeStamp
                    && this.compilerInfoModStamp == compilerInfoModStamp
                    && this.compilerInfoTimeStamp == compilerInfoTimeStamp;
        }
    }

    private ResErrorAnnotator() {
    }

    @VisibleForTesting
    static void clearCompilerArgsCache() {
        COMPILER_ARGS_CACHE.clear();
    }

    public static void invalidateCompilerArgsCacheUnder(@NotNull String rootPath) {
        COMPILER_ARGS_CACHE.keySet().removeIf(key -> FileUtil.isAncestor(rootPath, key.contentRootPath(), false));
    }

    public static @Nullable ORErrorAnnotator.InitialInfo<ResResolvedCompiler> collectInformation(@NotNull ResResolvedCompiler compiler, @NotNull Editor editor, @NotNull PsiFile psiFile) {
        VirtualFile contentRoot = compiler.getContentRoot();
        VirtualFile libRoot = contentRoot != null ? contentRoot.findFileByRelativePath("lib/bs") : null;
        VirtualFile virtualFile = ORFileUtils.getVirtualFile(psiFile);
        if (contentRoot == null || libRoot == null || virtualFile == null) {
            return null;
        }

        VirtualFile configFile = compiler.getConfigFile();
        BsConfig config = psiFile.getProject().getService(ORCompilerConfigManager.class).getConfig(configFile);
        VirtualFile compilerInfoFile = libRoot.findChild(COMPILER_INFO_JSON);
        VirtualFile ninjaFile = libRoot.findChild(BUILD_NINJA);

        if (shouldUseCompilerArgs(compilerInfoFile, ninjaFile)) {
            String relativePath = VfsUtilCore.getRelativePath(virtualFile, contentRoot, '/');
            if (relativePath == null) {
                return null;
            }
            VirtualFile rescriptBin = ResPlatform.findRescriptExecutable(psiFile.getProject(), configFile);
            if (rescriptBin == null) {
                rescriptBin = ResPlatform.findRescriptExecutable(psiFile.getProject(), virtualFile);
            }
            if (rescriptBin == null) {
                return null;
            }

            List<String> args = getCompilerArgs(contentRoot, configFile, compilerInfoFile, rescriptBin.getPath(), relativePath);
            if (args == null) {
                return null;
            }

            return new ORErrorAnnotator.InitialInfo<>(
                    compiler,
                    psiFile,
                    libRoot,
                    null,
                    editor,
                    args,
                    config != null ? config.getJsxVersion() : null,
                    config != null ? config.getJsxMode() : null,
                    config != null && config.isUncurried());
        }

        Ninja ninja = compiler.readNinjaBuild();
        if (ninja != null && config != null) {
            List<String> args = ResPlatform.isDevSource(virtualFile, contentRoot, config) ? ninja.getArgsDev() : ninja.getArgs();
            return new ORErrorAnnotator.InitialInfo<>(compiler, psiFile, libRoot, null, editor, args, config.getJsxVersion(), config.getJsxMode(), config.isUncurried());
        }

        return null;
    }

    @VisibleForTesting
    static boolean shouldUseCompilerArgs(@Nullable VirtualFile compilerInfoFile, @Nullable VirtualFile ninjaFile) {
        return (compilerInfoFile != null && !compilerInfoFile.isDirectory())
                || ninjaFile == null
                || ninjaFile.getLength() == 0;
    }

    @VisibleForTesting
    static @Nullable List<String> getCompilerArgs(
            @NotNull VirtualFile contentRoot,
            @NotNull VirtualFile configFile,
            @Nullable VirtualFile compilerInfoFile,
            @NotNull String rescriptBinPath,
            @NotNull String relativePath) {
        return getCompilerArgs(
                contentRoot,
                configFile,
                compilerInfoFile,
                relativePath,
                () -> invokeCompilerArgs(rescriptBinPath, contentRoot.getPath(), relativePath));
    }

    @VisibleForTesting
    static @Nullable List<String> getCompilerArgs(
            @NotNull VirtualFile contentRoot,
            @NotNull VirtualFile configFile,
            @Nullable VirtualFile compilerInfoFile,
            @NotNull String relativePath,
            @NotNull java.util.function.Supplier<@Nullable String> jsonSupplier) {
        long configModStamp = configFile.getModificationStamp();
        long configTimeStamp = configFile.getTimeStamp();
        long infoModStamp = compilerInfoFile != null ? compilerInfoFile.getModificationStamp() : -1L;
        long infoTimeStamp = compilerInfoFile != null ? compilerInfoFile.getTimeStamp() : -1L;

        CompilerArgsCacheKey key = new CompilerArgsCacheKey(contentRoot.getPath(), relativePath);
        CachedCompilerArgs cached = COMPILER_ARGS_CACHE.get(key);
        if (cached != null && cached.matches(configModStamp, configTimeStamp, infoModStamp, infoTimeStamp)) {
            return cached.args();
        }

        String jsonOutput = jsonSupplier.get();
        if (jsonOutput == null) {
            return null;
        }

        List<String> parsed = parseCompilerArgsJson(jsonOutput);
        if (parsed == null) {
            return null;
        }

        List<String> filtered = Collections.unmodifiableList(filterCompilerArgs(parsed));
        COMPILER_ARGS_CACHE.put(key, new CachedCompilerArgs(configModStamp, configTimeStamp, infoModStamp, infoTimeStamp, filtered));
        return filtered;
    }

    private static @Nullable String invokeCompilerArgs(@NotNull String rescriptBinPath, @NotNull String contentRootPath, @NotNull String relativePath) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(rescriptBinPath, "compiler-args", relativePath);
            builder.directory(new File(contentRootPath));
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);

            process = builder.start();
            StringBuilder stdout = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), UTF8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stdout.append(line).append('\n');
                }
            }

            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            if (!finished || process.exitValue() != 0) {
                LOG.debug("rescript compiler-args failed for " + relativePath);
                return null;
            }
            return stdout.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (IOException e) {
            LOG.info("Failed to invoke rescript compiler-args", e);
            return null;
        } finally {
            if (process != null) {
                process.destroyForcibly();
            }
        }
    }

    @VisibleForTesting
    static @Nullable List<String> parseCompilerArgsJson(@NotNull String json) {
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return null;
            }
            JsonElement argsElement = root.getAsJsonObject().get("compiler_args");
            if (argsElement == null || !argsElement.isJsonArray()) {
                return null;
            }
            JsonArray array = argsElement.getAsJsonArray();
            List<String> result = new ArrayList<>(array.size());
            for (JsonElement element : array) {
                if (element.isJsonPrimitive()) {
                    result.add(element.getAsString());
                }
            }
            return result;
        } catch (JsonParseException e) {
            LOG.debug("Failed to parse compiler-args JSON: " + e.getMessage());
            return null;
        }
    }

    @VisibleForTesting
    static @NotNull List<String> filterCompilerArgs(@NotNull List<String> rawArgs) {
        List<String> filtered = new ArrayList<>(rawArgs.size());
        int lastIndex = rawArgs.size() - 1;
        for (int i = 0; i < rawArgs.size(); i++) {
            String arg = rawArgs.get(i);
            if ("-bs-package-output".equals(arg)) {
                i++; // skip the output spec value too
                continue;
            }
            if ("-bin-annot".equals(arg)) {
                continue;
            }
            if (i == lastIndex && arg.endsWith(".ast")) {
                continue;
            }
            filtered.add(arg);
        }
        return filtered;
    }

    @VisibleForTesting
    static @NotNull List<String> buildCompileArguments(
            @NotNull List<String> baseArguments,
            @Nullable String jsxVersion,
            @Nullable String jsxMode,
            boolean uncurried,
            @NotNull String cmtFilePath,
            @NotNull String sourceTempFilePath) {
        List<String> arguments = new ArrayList<>(baseArguments.size() + 8);
        for (String arg : baseArguments) {
            if (!"-bin-annot".equals(arg)) {
                arguments.add(arg);
            }
        }

        if (jsxVersion != null && !arguments.contains("-bs-jsx")) {
            arguments.add("-bs-jsx");
            arguments.add(jsxVersion);
        }
        if (jsxMode != null && !arguments.contains("-bs-jsx-mode")) {
            arguments.add("-bs-jsx-mode");
            arguments.add(jsxMode);
        }
        if (uncurried && !arguments.contains("-uncurried")) {
            arguments.add("-uncurried");
        }

        arguments.add("-o");
        arguments.add(cmtFilePath);
        arguments.add(sourceTempFilePath);
        return arguments;
    }

    public static @Nullable ORErrorAnnotator.AnnotationResult doAnnotate(@NotNull InitialInfo<? extends ORResolvedCompiler<?>> initialInfo) {
        PsiFile sourcePsiFile = initialInfo.sourcePsiFile;
        Project project = sourcePsiFile.getProject();
        VirtualFile sourceFile = ORFileUtils.getVirtualFile(sourcePsiFile);
        if (sourceFile == null) {
            return null;
        }

        String nameWithoutExtension = sourceFile.getNameWithoutExtension();

        // Create and clean temporary compilation directory
        File tempCompilationDirectory = getOrCreateTempDirectory(project);
        cleanTempDirectory(tempCompilationDirectory, nameWithoutExtension);

        // Creates a temporary file on disk with a copy of the current document.
        // It'll be used by bsc for a temporary compilation
        File sourceTempFile = copyToTempFile(tempCompilationDirectory, sourcePsiFile, nameWithoutExtension);
        if (sourceTempFile == null) {
            return null;
        }
        LOG.trace("Wrote contents to temporary file", sourceTempFile);

        File cmtFile = new File(tempCompilationDirectory, nameWithoutExtension + ".cmt");

        List<String> arguments = buildCompileArguments(
                initialInfo.arguments,
                initialInfo.jsxVersion,
                initialInfo.jsxMode,
                initialInfo.uncurried,
                cmtFile.getPath(),
                sourceTempFile.getPath());

        long compilationStartTime = System.currentTimeMillis();

        // https://github.com/giraud/reasonml-idea-plugin/issues/362
        // lib directory can be invalidated after a clean
        if (!initialInfo.libRoot.isValid()) {
            LOG.debug("lib directory is invalid, skip compilation");
            return null;
        }

        List<OutputInfo> info = compile((ResResolvedCompiler) initialInfo.compiler, arguments, initialInfo.libRoot);

        if (LOG.isTraceEnabled()) {
            LOG.trace("Compilation done in " + (System.currentTimeMillis() - compilationStartTime) + "ms");
        }

        LOG.debug("Found info", info);

        File baseFile = new File(sourceTempFile.getParent(), com.intellij.openapi.util.io.FileUtil.getNameWithoutExtension(sourceTempFile));

        LOG.debug("Clear temporary files from base", baseFile);
        com.intellij.openapi.util.io.FileUtil.delete(sourceTempFile);
        com.intellij.openapi.util.io.FileUtil.delete(new File(baseFile.getPath() + ".cmi"));
        FileUtil.delete(new File(baseFile.getPath() + ".cmj"));
        // cmt is never deleted

        return new AnnotationResult(info, initialInfo.editor, cmtFile);
    }

    static @NotNull List<OutputInfo> compile(@NotNull ResResolvedCompiler compiler, @NotNull List<String> arguments, @NotNull VirtualFile workDir) {
        return compile(compiler.getPath(), arguments, new File(workDir.getPath()));
    }

    @VisibleForTesting
    static @NotNull List<OutputInfo> compile(@NotNull String bscPath, @NotNull List<String> arguments, @NotNull File workDir) {
        List<String> command = new ArrayList<>();
        command.add(bscPath);
        command.addAll(arguments.stream().filter(s -> !"-bin-annot".equals(s)).toList());

        if (LOG.isTraceEnabled()) {
            LOG.trace(Joiner.join(" ", command.toArray(new String[0])));
            LOG.trace("  work dir" + (workDir.isDirectory() ? " [valid]" : " [not valid]"), workDir);
        }

        Process process = null;
        try {
            CompilerProcessListener processListener = new CompilerProcessListener(new RescriptOutputAnalyzer());

            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(workDir);
            builder.environment().put("BS_VSCODE", "1");

            process = builder.start();
            try (BufferedReader stdErr = new BufferedReader(new InputStreamReader(process.getErrorStream(), UTF8))) {
                String line;
                while ((line = stdErr.readLine()) != null) {
                    processListener.onTextAvailable(line, ProcessOutputTypes.STDERR);
                }
            }
            return processListener.getOutputInfo();
        } catch (Exception e) {
            LOG.info("Execution error", e);
        } finally {
            if (process != null) {
                process.destroyForcibly();
            }
        }

        return emptyList();
    }
}
