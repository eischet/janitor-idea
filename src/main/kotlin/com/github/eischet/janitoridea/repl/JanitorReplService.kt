package com.github.eischet.janitoridea.repl

import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager
import java.nio.file.Path

@Service(Service.Level.PROJECT)
class JanitorReplService(private val project: Project) {
    @Volatile
    private var panel: JanitorReplPanel? = null

    fun registerPanel(panel: JanitorReplPanel) {
        this.panel = panel
    }

    /** Runs a script; [directory] is where its relative imports start. */
    fun runScript(text: String, sourceName: String?, directory: Path?) {
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("JanitorRepl")
        toolWindow?.show()
        panel?.runScript(text, sourceName, directory)
    }
}
