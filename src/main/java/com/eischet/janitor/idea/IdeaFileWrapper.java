package com.eischet.janitor.idea;

import com.eischet.janitor.api.Janitor;
import com.eischet.janitor.api.metadata.ScriptType;
import com.eischet.janitor.api.errors.runtime.JanitorNativeException;
import com.eischet.janitor.api.types.wrapped.JanitorWrapper;
import com.eischet.janitor.api.types.wrapped.WrapperDispatchTable;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;

import java.io.IOException;
import java.util.Arrays;

/**
 * Wraps a {@link VirtualFile}, giving Janitor scripts read/write access to files and
 * directories reachable from the IDE project.
 */
public class IdeaFileWrapper extends JanitorWrapper<VirtualFile> {

    static final WrapperDispatchTable<VirtualFile> dispatcher = new WrapperDispatchTable<>();

    static {
        dispatcher.setMetaData(Janitor.MetaData.CLASS, "IdeaFile");
        dispatcher.addStringProperty("name", self -> self.janitorGetHostValue().getName())
                .setMetaData(Janitor.MetaData.HELP, "name: The name of the file, with its extension.");
        dispatcher.addStringProperty("path", self -> self.janitorGetHostValue().getPath())
                .setMetaData(Janitor.MetaData.HELP, "path: The absolute path of the file.");
        dispatcher.addStringProperty("extension", self -> self.janitorGetHostValue().getExtension())
                .setMetaData(Janitor.MetaData.HELP, "extension: The extension without the dot, or null.");
        dispatcher.addBooleanProperty("exists", self -> self.janitorGetHostValue().exists())
                .setMetaData(Janitor.MetaData.HELP, "exists: True if the file exists.");
        dispatcher.addBooleanProperty("isDirectory", self -> self.janitorGetHostValue().isDirectory())
                .setMetaData(Janitor.MetaData.HELP, "isDirectory: True for a directory.");
        dispatcher.addBooleanProperty("isWritable", self -> self.janitorGetHostValue().isWritable())
                .setMetaData(Janitor.MetaData.HELP, "isWritable: True if the file can be written.");

        dispatcher.addObjectProperty("parent", self -> {
            final VirtualFile parent = self.janitorGetHostValue().getParent();
            return parent == null ? null : IdeaFileWrapper.of(parent);
        }).setMetaData(Janitor.MetaData.HELP, "parent: The directory of the file, or null.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.of(dispatcher));

        dispatcher.addMethod("readText", (self, process, args) -> {
            args.require(0);
            final VirtualFile file = self.janitorGetHostValue();
            try {
                return Janitor.string(ReadAction.compute(() -> VfsUtil.loadText(file)));
            } catch (IOException e) {
                throw new JanitorNativeException(process, "error reading file " + file.getPath(), e);
            }
        }).setMetaData(Janitor.MetaData.HELP, "readText(): Returns the content of the file as a string.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.STRING);

        dispatcher.addVoidMethod("writeText", (self, process, args) -> {
            args.require(1);
            final String text = args.getRequiredStringValue(0);
            final VirtualFile file = self.janitorGetHostValue();
            final IOException[] error = new IOException[1];
            IdeaSync.runOnEdt(() -> {
                try {
                    WriteAction.run(() -> VfsUtil.saveText(file, text));
                } catch (IOException e) {
                    error[0] = e;
                }
            });
            if (error[0] != null) {
                throw new JanitorNativeException(process, "error writing file " + file.getPath(), error[0]);
            }
        }).setMetaData(Janitor.MetaData.HELP, "writeText(text): Replaces the content of the file.");

        dispatcher.addMethod("children", (self, process, args) -> {
            args.require(0);
            final VirtualFile[] children = ReadAction.compute(self.janitorGetHostValue()::getChildren);
            return Janitor.list(Arrays.stream(children).map(IdeaFileWrapper::of));
        }).setMetaData(Janitor.MetaData.HELP, "children(): Returns the list of files and directories in this directory.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.listOf(ScriptType.of(dispatcher)));

        dispatcher.addMethod("child", (self, process, args) -> {
            args.require(1);
            final String name = args.getRequiredStringValue(0);
            final VirtualFile child = ReadAction.compute(() -> self.janitorGetHostValue().findChild(name));
            return child == null ? com.eischet.janitor.api.types.builtin.JNull.NULL : IdeaFileWrapper.of(child);
        }).setMetaData(Janitor.MetaData.HELP, "child(name): Returns the file or directory with this name in this directory, or null.")
                .setMetaData(Janitor.MetaData.RETURNS, ScriptType.of(dispatcher));
    }

    public IdeaFileWrapper(final VirtualFile file) {
        super(dispatcher, file);
    }

    public static IdeaFileWrapper of(final VirtualFile file) {
        return new IdeaFileWrapper(file);
    }

}
