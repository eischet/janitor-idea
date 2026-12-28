package com.github.eischet.janitoridea.janitor

import com.eischet.janitor.docusign.DocusignModule
import com.eischet.janitor.env.JanitorDefaultEnvironment
import com.eischet.janitor.idea.IdeaWrapper
import com.eischet.janitor.modules.common.JanitorModulesCommon
import com.eischet.janitor.modules.commonmark.CommonMarkModule
import com.eischet.janitor.modules.enet.EnetModule
import com.eischet.janitor.modules.excel.ExcelModule
import com.eischet.janitor.modules.hue.HueModule
import com.eischet.janitor.modules.janitor.JanitorInternalsModule
import com.eischet.janitor.modules.mcp.McpModule
import com.eischet.janitor.modules.msgraph.MsGraphModule
import com.eischet.janitor.modules.mustang.MustangModule
import com.eischet.janitor.modules.pdf.PdfModule
import com.eischet.janitor.modules.word.WordModule
import com.eischet.janitor.runtime.JanitorFormattingGerman
import com.intellij.openapi.project.Project
import java.nio.file.Path

class IdeScriptingEnvironment(
    private val project: Project,
    private val warnSink: (String) -> Unit
) : JanitorDefaultEnvironment(JanitorFormattingGerman()) {

    private val fileModules = IdeFileModules(project)

    /** Where `import "./foo" as foo;` looks if the code does not come from a file itself; null for the project directory. */
    var importDirectory: Path? by fileModules::directory

    init {
        JanitorInternalsModule.host = "idea" // what scripts see as janitor.host
        builtinScope.bind("ide", IdeaWrapper.of(project))
        // the same modules as the standalone REPL; scripts here are the user's own, so files and os are included
        JanitorModulesCommon.registerCommonModules(this, true)
        addModule(CommonMarkModule.REGISTRATION)
        addModule(MustangModule.REGISTRATION)
        addModule(DocusignModule.REGISTRATION)
        addModule(MsGraphModule.REGISTRATION)
        addModule(McpModule.REGISTRATION)
        addModule(HueModule.REGISTRATION)
        addModule(EnetModule.REGISTRATION)
        addModule(PdfModule.REGISTRATION)
        addModule(ExcelModule.REGISTRATION)
        addModule(WordModule.REGISTRATION)
        addModuleResolver(fileModules)
    }

    override fun warn(message: String?) {
        if (message.isNullOrBlank()) {
            return
        }
        warnSink(message)
    }
}
