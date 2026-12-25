package com.reason.ide;

import com.intellij.openapi.*;
import com.intellij.openapi.application.*;
import com.intellij.openapi.components.*;
import com.intellij.openapi.editor.*;
import com.intellij.openapi.editor.event.*;
import com.intellij.openapi.fileEditor.*;
import com.intellij.openapi.fileTypes.*;
import com.intellij.openapi.project.*;
import com.intellij.openapi.util.*;
import com.intellij.openapi.vfs.*;
import com.intellij.psi.*;
import com.intellij.util.messages.*;
import com.reason.*;
import com.reason.hints.*;
import com.reason.ide.hints.*;
import org.jetbrains.annotations.*;

import static com.intellij.openapi.fileEditor.FileEditorManagerListener.*;

@Service(Service.Level.PROJECT)
public final class OREditorTracker implements Disposable {
    private static final Key<Boolean> LISTENERS_ATTACHED = Key.create("OREditorTracker.LISTENERS_ATTACHED");
    private final MessageBusConnection m_messageBusConnection;

    public static void ensureInitialized(@NotNull Project project) {
        if (!project.isDisposed()) {
            project.getService(OREditorTracker.class);
        }
    }

    public OREditorTracker(@NotNull Project project) {
        m_messageBusConnection = project.getMessageBus().connect(this);

        m_messageBusConnection.subscribe(FILE_EDITOR_MANAGER, new FileEditorManagerListener() {
            // When a file is opened inside an editor, we check that rincewind is present
            // we also register document listeners to detect changes
            @Override
            public void fileOpened(@NotNull FileEditorManager source, @NotNull VirtualFile file) {
                InsightManager insightManager = project.getService(InsightManager.class);
                if (insightManager != null) {
                    insightManager.downloadRincewindIfNeeded(file);
                }

                for (FileEditor editor : source.getAllEditors(file)) {
                    attachListeners(project, editor, file);
                }
            }

            // On tab change, we refresh inferred types
            @Override
            public void selectionChanged(@NotNull FileEditorManagerEvent event) {
                VirtualFile newFile = event.getNewFile();
                FileType fileType = newFile == null ? null : newFile.getFileType();
                if (FileHelper.isCompilable(fileType)) {
                    PsiFile psiFile = InferredTypesService.getPsiFile(project);
                    if (psiFile != null) {
                        InferredTypesService.queryTypes(project, psiFile);
                    }
                }
            }
        });

        Application app = ApplicationManager.getApplication();
        if (app.isDispatchThread()) {
            attachToOpenEditors(project);
        } else {
            app.invokeLater(() -> attachToOpenEditors(project), project.getDisposed());
        }
    }

    private static void attachToOpenEditors(@NotNull Project project) {
        if (project.isDisposed()) {
            return;
        }
        FileEditorManager editorManager = FileEditorManager.getInstance(project);
        if (editorManager == null) {
            return;
        }
        for (FileEditor editor : editorManager.getAllEditors()) {
            attachListeners(project, editor, editor.getFile());
        }
    }

    private static void attachListeners(@NotNull Project project, @NotNull FileEditor editor, @Nullable VirtualFile file) {
        if (!(editor instanceof TextEditor textEditor)) {
            return;
        }
        VirtualFile targetFile = file != null ? file : editor.getFile();
        if (targetFile == null) {
            return;
        }
        boolean compilable = FileHelper.isCompilable(targetFile.getFileType());
        if (!compilable && !FileHelper.isRescriptConfigJson(targetFile)) {
            return;
        }
        if (Boolean.TRUE.equals(editor.getUserData(LISTENERS_ATTACHED))) {
            return;
        }

        editor.putUserData(LISTENERS_ATTACHED, Boolean.TRUE);
        if (compilable) {
            Document document = textEditor.getEditor().getDocument();
            document.addDocumentListener(new ORDocumentEventListener(textEditor), editor);
        }

        CompileOnSave saveListener = new CompileOnSave(project, targetFile);
        editor.addPropertyChangeListener(saveListener);
        Disposer.register(editor, () -> editor.removePropertyChangeListener(saveListener));
    }

    @Override
    public void dispose() {
        m_messageBusConnection.disconnect();
    }

    static class ORDocumentEventListener implements DocumentListener {
        private final TextEditor m_textEditor;
        private int m_oldLinesCount;

        public ORDocumentEventListener(TextEditor textEditor) {
            m_textEditor = textEditor;
        }

        @Override
        public void beforeDocumentChange(@NotNull DocumentEvent event) {
            Document document = event.getDocument();
            m_oldLinesCount = document.getLineCount();
        }

        // When document lines count change, we need to move the type annotations for line painter
        @Override
        public void documentChanged(@NotNull DocumentEvent event) {
            Document document = event.getDocument();

            int newLineCount = document.getLineCount();
            if (newLineCount != m_oldLinesCount) {
                VirtualFile file = FileDocumentManager.getInstance().getFile(document);
                CodeLens codeLens = file == null ? null : file.getUserData(CodeLens.CODE_LENS);
                if (codeLens != null) {
                    LogicalPosition cursorPosition = m_textEditor.getEditor().offsetToLogicalPosition(event.getOffset());
                    int direction = newLineCount - m_oldLinesCount;
                    codeLens.move(cursorPosition, direction);
                }
            }
        }
    }
}
