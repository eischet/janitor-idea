package com.eischet.janitor.idea;

import com.eischet.janitor.api.Janitor;
import com.eischet.janitor.api.metadata.ScriptType;
import com.eischet.janitor.api.types.builtin.JNull;
import com.eischet.janitor.api.types.wrapped.JanitorWrapper;
import com.eischet.janitor.api.types.wrapped.WrapperDispatchTable;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;

import java.nio.file.Path;
import java.util.Arrays;

public class IdeaWrapper extends JanitorWrapper<Project> {
    private static final WrapperDispatchTable<Project> dispatcher = new WrapperDispatchTable<>();

    static {
        dispatcher.addStringProperty("name", self -> self.janitorGetHostValue().getName())
                .setMetaData(Janitor.MetaData.HELP, "name: The name of the project.");
        dispatcher.addStringProperty("basePath", self -> self.janitorGetHostValue().getBasePath())
                .setMetaData(Janitor.MetaData.HELP, "basePath: The directory of the project, or null if it has none.");

        dispatcher.addVoidMethod("openSettings", (self, process, args) -> {
            Project project = self.janitorGetHostValue();
            ApplicationManager.getApplication().invokeLater(() ->
                    ShowSettingsUtil.getInstance().showSettingsDialog(project));
        }).setMetaData(Janitor.MetaData.HELP, "openSettings(): Opens the settings dialog of the IDE.");

        dispatcher.addVoidMethod("notify", (self, process, args) -> {
            args.require(1, 2);
            final String message = args.getRequiredStringValue(0);
            final String kind = args.getOptionalStringValue(1, "info");
            final NotificationType type = switch (kind.toLowerCase()) {
                case "warning", "warn" -> NotificationType.WARNING;
                case "error" -> NotificationType.ERROR;
                default -> NotificationType.INFORMATION;
            };
            NotificationGroupManager.getInstance()
                    .getNotificationGroup("Janitor")
                    .createNotification(message, type)
                    .notify(self.janitorGetHostValue());
        }).setMetaData(Janitor.MetaData.HELP, "notify(message, kind): Shows a notification; kind is \"info\" (the default), \"warning\" or \"error\".");

        dispatcher.addVoidMethod("showMessage", (self, process, args) -> {
            args.require(1, 2);
            final String message = args.getRequiredStringValue(0);
            final String title = args.getOptionalStringValue(1, "Janitor");
            final Project project = self.janitorGetHostValue();
            IdeaSync.runOnEdt(() -> Messages.showInfoMessage(project, message, title));
        }).setMetaData(Janitor.MetaData.HELP, "showMessage(message, title): Shows a message in a dialog; the title is optional.");

        dispatcher.addVoidMethod("showError", (self, process, args) -> {
            args.require(1, 2);
            final String message = args.getRequiredStringValue(0);
            final String title = args.getOptionalStringValue(1, "Janitor");
            final Project project = self.janitorGetHostValue();
            IdeaSync.runOnEdt(() -> Messages.showErrorDialog(project, message, title));
        }).setMetaData(Janitor.MetaData.HELP, "showError(message, title): Shows an error in a dialog; the title is optional.");

        dispatcher.addMethod("confirm", (self, process, args) -> {
            args.require(1, 2);
            final String message = args.getRequiredStringValue(0);
            final String title = args.getOptionalStringValue(1, "Janitor");
            final Project project = self.janitorGetHostValue();
            final int result = IdeaSync.computeOnEdt(() -> Messages.showYesNoDialog(project, message, title, null));
            return result == Messages.YES ? Janitor.TRUE : Janitor.FALSE;
        }).setMetaData(Janitor.MetaData.HELP, "confirm(message, title): Asks a yes/no question in a dialog and returns true for yes; the title is optional.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.BOOL);

        dispatcher.addMethod("askInput", (self, process, args) -> {
            args.require(1, 3);
            final String message = args.getRequiredStringValue(0);
            final String title = args.getOptionalStringValue(1, "Janitor");
            final String initialValue = args.getOptionalStringValue(2, "");
            final Project project = self.janitorGetHostValue();
            final String result = IdeaSync.computeOnEdt(() ->
                    Messages.showInputDialog(project, message, title, null, initialValue, null));
            return result == null ? JNull.NULL : Janitor.string(result);
        }).setMetaData(Janitor.MetaData.HELP, "askInput(message, title, initialValue): Asks for a text in a dialog and returns it, or null if cancelled; title and initial value are optional.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.STRING);

        dispatcher.addMethod("currentFile", (self, process, args) -> {
            args.require(0);
            final Project project = self.janitorGetHostValue();
            final VirtualFile[] files = IdeaSync.computeOnEdt(() -> FileEditorManager.getInstance(project).getSelectedFiles());
            return files.length == 0 ? JNull.NULL : IdeaFileWrapper.of(files[0]);
        }).setMetaData(Janitor.MetaData.HELP, "currentFile(): Returns the file selected in the editor, or null.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.of(IdeaFileWrapper.dispatcher));

        dispatcher.addMethod("currentEditor", (self, process, args) -> {
            args.require(0);
            final Project project = self.janitorGetHostValue();
            final Editor editor = IdeaSync.computeOnEdt(() -> FileEditorManager.getInstance(project).getSelectedTextEditor());
            return editor == null ? JNull.NULL : IdeaEditorWrapper.of(editor);
        }).setMetaData(Janitor.MetaData.HELP, "currentEditor(): Returns the selected text editor, or null.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.of(IdeaEditorWrapper.dispatcher));

        dispatcher.addMethod("openFiles", (self, process, args) -> {
            args.require(0);
            final Project project = self.janitorGetHostValue();
            final VirtualFile[] files = IdeaSync.computeOnEdt(() -> FileEditorManager.getInstance(project).getOpenFiles());
            return Janitor.list(Arrays.stream(files).map(IdeaFileWrapper::of));
        }).setMetaData(Janitor.MetaData.HELP, "openFiles(): Returns the list of files open in editors.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.listOf(ScriptType.of(IdeaFileWrapper.dispatcher)));

        dispatcher.addMethod("findFile", (self, process, args) -> {
            args.require(1);
            final String path = args.getRequiredStringValue(0);
            final Project project = self.janitorGetHostValue();
            final String basePath = project.getBasePath();
            final Path requested = Path.of(path);
            final Path resolved = requested.isAbsolute() || basePath == null
                    ? requested
                    : Path.of(basePath).resolve(path);
            final VirtualFile file = LocalFileSystem.getInstance().findFileByNioFile(resolved);
            return file == null ? JNull.NULL : IdeaFileWrapper.of(file);
        }).setMetaData(Janitor.MetaData.HELP, "findFile(path): Returns the file at a path, absolute or relative to the project, or null.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.of(IdeaFileWrapper.dispatcher));
    }

    public IdeaWrapper(Project project) { super(dispatcher, project); }
    public static IdeaWrapper of(Project project) { return new IdeaWrapper(project); }
}
