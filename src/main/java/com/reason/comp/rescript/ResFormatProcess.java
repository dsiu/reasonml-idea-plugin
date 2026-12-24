package com.reason.comp.rescript;

import com.intellij.openapi.components.*;
import com.intellij.openapi.editor.ex.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.vfs.*;
import jpsplugin.com.reason.*;
import org.jetbrains.annotations.*;

import java.io.*;
import java.util.concurrent.*;

import static jpsplugin.com.reason.Platform.*;

@Service(Service.Level.PROJECT)
public final class ResFormatProcess {
    private static final Log LOG = Log.create("format.rescript");

    private final Project m_project;

    public ResFormatProcess(@NotNull Project project) {
        m_project = project;
    }

    @NotNull
    public String format(@NotNull VirtualFile sourceFile, boolean isInterface, @NotNull String code) {
        if (code.isEmpty()) {
            return code;
        }

        VirtualFile rescriptBin = ResPlatform.findRescriptExecutable(m_project, sourceFile);
        if (rescriptBin != null) {
            if (LOG.isDebugEnabled()) {
                LOG.debug("Formatting " + sourceFile.getPath() + " via rescript stdin for project [" + m_project + "]");
            }
            return formatWithRescriptStdin(rescriptBin.getPath(), isInterface, code);
        }

        VirtualFile fmtBin = ResPlatform.findBscExecutable(m_project, sourceFile);
        if (fmtBin == null) {
            LOG.debug("No rescript binary found, format cancelled");
            return code;
        }

        if (LOG.isDebugEnabled()) {
            LOG.debug("Formatting " + sourceFile.getPath() + " via legacy bsc for project [" + m_project + "]");
        }

        return formatWithLegacyBsc(fmtBin.getPath(), isInterface, code);
    }

    @VisibleForTesting
    static @NotNull String formatWithRescriptStdin(@NotNull String rescriptBinPath, boolean isInterface, @NotNull String code) {
        if (code.isEmpty()) {
            return code;
        }

        ProcessBuilder processBuilder = new ProcessBuilder(rescriptBinPath, "format", "--stdin", isInterface ? ".resi" : ".res");
        processBuilder.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process fmt = null;
        try {
            fmt = processBuilder.start();
            try (OutputStream stdin = fmt.getOutputStream()) {
                stdin.write(code.getBytes(UTF8));
                stdin.flush();
            }

            String newText = new String(fmt.getInputStream().readAllBytes(), UTF8);
            boolean finished = fmt.waitFor(10, TimeUnit.SECONDS);
            if (finished && fmt.exitValue() == 0 && !newText.isEmpty()) {
                return applyNewLineAtEOF(newText);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn(e);
        } finally {
            if (fmt != null) {
                fmt.destroyForcibly();
            }
        }

        // Something bad happened or syntax error occurred, keep file unchanged
        return code;
    }

    private static @NotNull String formatWithLegacyBsc(@NotNull String fmtBinPath, boolean isInterface, @NotNull String code) {
        try (AutoDeletingTempFile tempFile = new AutoDeletingTempFile("fileToFormat", isInterface ? ".resi" : ".res")) {
            tempFile.write(code, UTF8);

            ProcessBuilder processBuilder = new ProcessBuilder(fmtBinPath, "-format", tempFile.getPath());
            Process fmt = null;
            try {
                fmt = processBuilder.start();
                BufferedReader reader = new BufferedReader(new InputStreamReader(fmt.getInputStream(), UTF8));
                BufferedReader errReader = new BufferedReader(new InputStreamReader(fmt.getErrorStream(), UTF8));

                Streams.waitUntilReady(reader, errReader);
                final boolean[] empty = {true};

                StringBuilder msgBuffer = new StringBuilder();
                if (!errReader.ready()) {
                    reader
                            .lines()
                            .forEach(
                                    line -> {
                                        if (empty[0]) {
                                            empty[0] = false;
                                        } else {
                                            msgBuffer.append('\n');
                                        }
                                        msgBuffer.append(line);
                                    });
                    String newText = msgBuffer.toString();
                    if (!code.isEmpty() && !newText.isEmpty()) { // additional protection
                        return applyNewLineAtEOF(newText);
                    }
                }
            } catch (IOException | RuntimeException e) {
                LOG.warn(e);
            } finally {
                if (fmt != null) {
                    fmt.destroyForcibly();
                }
            }
        } catch (IOException e) {
            LOG.error(e.getMessage());
        }

        // Something bad happened, do nothing
        return code;
    }

    private static @NotNull String applyNewLineAtEOF(@NotNull String newText) {
        EditorSettingsExternalizable editorSettings = EditorSettingsExternalizable.getInstance();
        boolean ensureNewLineAtEOF = editorSettings != null && editorSettings.isEnsureNewLineAtEOF();
        boolean addNewLine = ensureNewLineAtEOF && newText.charAt(newText.length() - 1) != '\n';
        return addNewLine ? newText + '\n' : newText;
    }
}
