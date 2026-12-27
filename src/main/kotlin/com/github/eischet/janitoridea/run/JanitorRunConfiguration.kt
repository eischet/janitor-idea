package com.github.eischet.janitoridea.run

import com.github.eischet.janitoridea.JanitorIcons
import com.github.eischet.janitoridea.language.JanitorFileType
import com.intellij.execution.ExecutionException
import com.intellij.execution.Executor
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.LocatableConfigurationBase
import com.intellij.execution.configurations.LocatableRunConfigurationOptions
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.execution.configurations.runConfigurationType
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.util.NotNullLazyValue
import com.intellij.openapi.util.io.FileUtil
import com.intellij.ui.components.JBCheckBox
import com.intellij.util.ui.FormBuilder
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.swing.JComponent

class JanitorConfigurationType : SimpleConfigurationType(
    "JanitorScript",
    "Janitor Script",
    "Runs or debugs a Janitor script inside the IDE",
    NotNullLazyValue.createValue { JanitorIcons.FILE }
) {
    override fun createTemplateConfiguration(project: Project): RunConfiguration = JanitorRunConfiguration(project, this, "")

    override fun getOptionsClass(): Class<out BaseState> = JanitorRunOptions::class.java

    companion object {
        fun getInstance(): JanitorConfigurationType = runConfigurationType<JanitorConfigurationType>()
    }
}

class JanitorRunOptions : LocatableRunConfigurationOptions() {
    var script by string()
    var pauseOnErrors by property(false)
}

/** Runs a script file inside the IDE, on a thread of its own. */
class JanitorRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
    LocatableConfigurationBase<JanitorRunOptions>(project, factory, name) {

    /** The path of the script, with "/" on all systems, so that the platform can store it relative to the project. */
    var script: String
        get() = options.script.orEmpty()
        set(value) {
            options.script = FileUtil.toSystemIndependentName(value.trim())
        }

    /** Whether the debugger also pauses where an error occurs. */
    var pauseOnErrors: Boolean
        get() = options.pauseOnErrors
        set(value) {
            options.pauseOnErrors = value
        }

    override fun getOptions(): JanitorRunOptions = super.getOptions() as JanitorRunOptions

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = JanitorSettingsEditor(project)

    override fun suggestedName(): String? = script.substringAfterLast('/').ifEmpty { null }

    override fun checkConfiguration() {
        if (script.isEmpty()) {
            throw RuntimeConfigurationError("No script file is set")
        }
        scriptPath() ?: throw RuntimeConfigurationError("The script file does not exist: $script")
    }

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState {
        val path = scriptPath() ?: throw ExecutionException("The script file does not exist: $script")
        return JanitorRunState(project, path)
    }

    private fun scriptPath(): Path? = try {
        Path.of(script).takeIf { script.isNotEmpty() && Files.isRegularFile(it) }
    } catch (_: InvalidPathException) {
        null
    }
}

private class JanitorSettingsEditor(project: Project) : SettingsEditor<JanitorRunConfiguration>() {
    private val script = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(project, FileChooserDescriptorFactory.createSingleFileDescriptor(JanitorFileType.INSTANCE))
    }
    private val pauseOnErrors = JBCheckBox("Pause on errors when debugging, even if the script catches them")

    override fun resetEditorFrom(configuration: JanitorRunConfiguration) {
        script.text = FileUtil.toSystemDependentName(configuration.script)
        pauseOnErrors.isSelected = configuration.pauseOnErrors
    }

    override fun applyEditorTo(configuration: JanitorRunConfiguration) {
        configuration.script = script.text
        configuration.pauseOnErrors = pauseOnErrors.isSelected
    }

    override fun createEditor(): JComponent =
        FormBuilder.createFormBuilder()
            .addLabeledComponent("Script file:", script)
            .addComponent(pauseOnErrors)
            .panel
}
