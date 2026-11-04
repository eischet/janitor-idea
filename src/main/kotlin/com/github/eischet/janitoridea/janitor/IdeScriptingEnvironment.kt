package com.github.eischet.janitoridea.janitor

import com.eischet.janitor.docusign.DocusignModule
import com.eischet.janitor.env.JanitorDefaultEnvironment
import com.eischet.janitor.idea.IdeaWrapper
import com.eischet.janitor.modules.common.JanitorModulesCommon
import com.eischet.janitor.modules.commonmark.CommonMarkModule
import com.eischet.janitor.modules.mcp.McpModule
import com.eischet.janitor.modules.msgraph.MsGraphModule
import com.eischet.janitor.modules.mustang.MustangModule
import com.eischet.janitor.modules.pdf.PdfModule
import com.eischet.janitor.runtime.JanitorFormattingGerman
import com.intellij.openapi.project.Project

class IdeScriptingEnvironment(
    private val project: Project,
    private val warnSink: (String) -> Unit
) : JanitorDefaultEnvironment(JanitorFormattingGerman()) {

    init {
        builtinScope.bind("ide", IdeaWrapper.of(project))
        // the same modules as the standalone REPL; scripts here are the user's own, so files and os are included
        JanitorModulesCommon.registerCommonModules(this, true)
        addModule(CommonMarkModule.REGISTRATION)
        addModule(MustangModule.REGISTRATION)
        addModule(DocusignModule.REGISTRATION)
        addModule(MsGraphModule.REGISTRATION)
        addModule(McpModule.REGISTRATION)
        addModule(PdfModule.REGISTRATION)
    }

    override fun warn(message: String?) {
        if (message.isNullOrBlank()) {
            return
        }
        warnSink(message)
    }
}
