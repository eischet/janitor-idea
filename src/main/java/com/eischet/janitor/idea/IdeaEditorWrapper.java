package com.eischet.janitor.idea;

import com.eischet.janitor.api.Janitor;
import com.eischet.janitor.api.metadata.ScriptType;
import com.eischet.janitor.api.types.wrapped.JanitorWrapper;
import com.eischet.janitor.api.types.wrapped.WrapperDispatchTable;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.vfs.VirtualFile;

/**
 * Wraps an {@link Editor}, giving Janitor scripts access to the document text, the
 * current selection and the caret of a text editor open in the IDE.
 */
public class IdeaEditorWrapper extends JanitorWrapper<Editor> {

    static final WrapperDispatchTable<Editor> dispatcher = new WrapperDispatchTable<>();

    static {
        dispatcher.setMetaData(Janitor.MetaData.CLASS, "IdeaEditor");
        dispatcher.addStringProperty("text",
                self -> ReadAction.compute(() -> self.janitorGetHostValue().getDocument().getText()),
                (self, value) -> {
                    final Editor editor = self.janitorGetHostValue();
                    final Document document = editor.getDocument();
                    final String newText = value == null ? "" : value;
                    IdeaSync.runOnEdt(() -> WriteCommandAction.runWriteCommandAction(
                            editor.getProject(), "Janitor: Edit Document", null, () -> document.setText(newText)));
                })
                .setMetaData(Janitor.MetaData.HELP, "text: The text of the document; can be assigned.");

        dispatcher.addStringProperty("selectedText", self -> self.janitorGetHostValue().getSelectionModel().getSelectedText())
                .setMetaData(Janitor.MetaData.HELP, "selectedText: The selected text, or null.");

        dispatcher.addIntegerProperty("caretOffset",
                self -> self.janitorGetHostValue().getCaretModel().getOffset(),
                (self, value) -> self.janitorGetHostValue().getCaretModel().moveToOffset(value))
                .setMetaData(Janitor.MetaData.HELP, "caretOffset: The position of the caret in the text, beginning with 0; can be assigned.");

        dispatcher.addIntegerProperty("caretLine", self -> self.janitorGetHostValue().getCaretModel().getLogicalPosition().line)
                .setMetaData(Janitor.MetaData.HELP, "caretLine: The line of the caret, beginning with 0.");
        dispatcher.addIntegerProperty("caretColumn", self -> self.janitorGetHostValue().getCaretModel().getLogicalPosition().column)
                .setMetaData(Janitor.MetaData.HELP, "caretColumn: The column of the caret, beginning with 0.");

        dispatcher.addObjectProperty("file", self -> {
            final VirtualFile file = FileDocumentManager.getInstance().getFile(self.janitorGetHostValue().getDocument());
            return file == null ? null : IdeaFileWrapper.of(file);
        }).setMetaData(Janitor.MetaData.HELP, "file: The file in the editor, or null.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.of(IdeaFileWrapper.dispatcher));

        dispatcher.addVoidMethod("insertText", (self, process, args) -> {
            args.require(1);
            final String text = args.getRequiredStringValue(0);
            final Editor editor = self.janitorGetHostValue();
            final Document document = editor.getDocument();
            final int offset = editor.getCaretModel().getOffset();
            IdeaSync.runOnEdt(() -> WriteCommandAction.runWriteCommandAction(
                    editor.getProject(), "Janitor: Insert Text", null, () -> document.insertString(offset, text)));
        }).setMetaData(Janitor.MetaData.HELP, "insertText(text): Inserts a text at the caret.");
    }

    public IdeaEditorWrapper(final Editor editor) {
        super(dispatcher, editor);
    }

    public static IdeaEditorWrapper of(final Editor editor) {
        return new IdeaEditorWrapper(editor);
    }

}
