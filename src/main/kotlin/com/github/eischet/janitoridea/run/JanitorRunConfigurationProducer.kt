package com.github.eischet.janitoridea.run

import com.github.eischet.janitoridea.language.JanitorFile
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.Ref
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile

/** Offers Run and Debug for script files, e.g. in the context menu. */
class JanitorRunConfigurationProducer : LazyRunConfigurationProducer<JanitorRunConfiguration>(), DumbAware {
    override fun getConfigurationFactory(): ConfigurationFactory = JanitorConfigurationType.getInstance()

    override fun setupConfigurationFromContext(
        configuration: JanitorRunConfiguration, context: ConfigurationContext, sourceElement: Ref<PsiElement>
    ): Boolean {
        configuration.script = scriptOf(context) ?: return false
        configuration.setGeneratedName()
        return true
    }

    override fun isConfigurationFromContext(configuration: JanitorRunConfiguration, context: ConfigurationContext): Boolean =
        scriptOf(context) == configuration.script

    private fun scriptOf(context: ConfigurationContext): String? =
        context.psiLocation?.containingFile?.takeIf(::isRunnable)?.virtualFile?.path
}

/** The icon for running and debugging next to the first line. */
class JanitorRunLineMarkerContributor : RunLineMarkerContributor(), DumbAware {
    override fun getInfo(element: PsiElement): Info? =
        if (element.firstChild == null && element.textLength > 0 && element.textRange.startOffset == 0 && isRunnable(element.containingFile)) {
            withExecutorActions(AllIcons.RunConfigurations.TestState.Run)
        } else {
            null
        }
}

// not scripts inside other files, or the expressions of the debugger
private fun isRunnable(file: PsiFile?): Boolean = file is JanitorFile && file.virtualFile?.isInLocalFileSystem == true
