package com.reason.ide.console.rescript;

import com.intellij.execution.filters.*;
import com.intellij.openapi.application.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.util.*;
import com.intellij.openapi.vfs.*;
import com.reason.comp.rescript.*;
import com.reason.ide.console.*;
import org.jetbrains.annotations.*;

import java.io.*;
import java.util.*;
import java.util.regex.*;

import static com.reason.comp.CompilerOutputAnalyzer.*;
import static java.lang.Integer.*;

/**
 * Filter consoles output to add hyperlink to file reference.
 * <p>
 * OCaml (from <a href="https://github.com/Chris00/tuareg/blob/master/compilation.txt">https://github.com/Chris00/tuareg/blob/master/compilation.txt</a>)
 * File "xxx.ml", line x, characters x-y:
 * File "xxx.ml", lines x-y, characters x-y:
 */
public class RescriptConsoleFilter extends ORConsoleFilter {

    public RescriptConsoleFilter(@NotNull Project project) {
        super(project);
    }

    @Override
    public @Nullable Result applyFilter(@NotNull String line, int entireLength) {
        boolean isFileLocation = line.trim().startsWith("File");
        Pattern pattern = isFileLocation ? FILE_LOCATION : SYNTAX_LOCATION;
        Matcher matcher = pattern.matcher(line);
        if (matcher.find()) {
            try {
                int startPoint = entireLength - line.length();
                int documentLine = Math.max(0, parseInt(matcher.group(2)) - 1);
                int documentColumn;
                if (isFileLocation) {
                    String colGroup = matcher.group(4);
                    documentColumn = colGroup != null ? parseInt(colGroup) : 0;
                } else {
                    String colGroup = matcher.group(3);
                    documentColumn = colGroup != null ? Math.max(0, parseInt(colGroup) - 1) : 0;
                }
                OpenFileHyperlinkInfo hyperlinkInfo = getHyperlinkInfo(matcher.group(1), documentLine, documentColumn);

                return new Result(startPoint + matcher.start(1), startPoint + matcher.end(1), hyperlinkInfo);
            } catch (NumberFormatException e) {
                LOG.error("Format exception for line [" + line + "]", e);
            }
        }

        return null;
    }

    @Override
    protected @Nullable OpenFileHyperlinkInfo getHyperlinkInfo(String filePath, int documentLine, int documentColumn) {
        VirtualFile sourceFile = resolveSourceFile(filePath);
        if (sourceFile != null) {
            return new OpenFileHyperlinkInfo(myProject, sourceFile, documentLine, documentColumn);
        }
        return null;
    }

    private @Nullable VirtualFile resolveSourceFile(@Nullable String filePath) {
        if (filePath == null || filePath.isBlank()) {
            return null;
        }

        VirtualFile sourceFile = LocalFileSystem.getInstance().findFileByPath(filePath);
        if (sourceFile != null) {
            return sourceFile;
        }

        if (new File(filePath).isAbsolute()) {
            return null;
        }

        String relativePath = filePath.replace('\\', '/');
        if (relativePath.startsWith("./")) {
            relativePath = relativePath.substring(2);
        }

        ResCompiler compiler = myProject.getService(ResCompiler.class);
        if (compiler != null) {
            VirtualFile activeConfigDir = compiler.getActiveConfigDir();
            if (activeConfigDir != null && activeConfigDir.isValid()) {
                sourceFile = activeConfigDir.findFileByRelativePath(relativePath);
                if (sourceFile != null) {
                    return sourceFile;
                }
            }
            for (VirtualFile configDir : compiler.getActiveConfigDirs()) {
                if (configDir != null && configDir.isValid()) {
                    sourceFile = configDir.findFileByRelativePath(relativePath);
                    if (sourceFile != null) {
                        return sourceFile;
                    }
                }
            }
        }

        List<VirtualFile> configFiles = ApplicationManager.getApplication().runReadAction(
                (Computable<List<VirtualFile>>) () -> DumbService.isDumb(myProject) ? Collections.emptyList() : ResPlatform.findConfigFiles(myProject));
        for (VirtualFile configFile : configFiles) {
            VirtualFile configDir = configFile.getParent();
            if (configDir != null && configDir.isValid()) {
                sourceFile = configDir.findFileByRelativePath(relativePath);
                if (sourceFile != null) {
                    return sourceFile;
                }
            }
        }

        String basePath = myProject.getBasePath();
        if (basePath != null) {
            VirtualFile baseDir = LocalFileSystem.getInstance().findFileByPath(basePath);
            if (baseDir != null && baseDir.isValid()) {
                return baseDir.findFileByRelativePath(relativePath);
            }
        }

        return null;
    }
}
