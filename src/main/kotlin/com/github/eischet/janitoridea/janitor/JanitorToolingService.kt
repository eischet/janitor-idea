package com.github.eischet.janitoridea.janitor

import com.eischet.janitor.api.Janitor
import com.eischet.janitor.api.JanitorScriptProcess
import com.eischet.janitor.api.errors.compiler.JanitorCompilerException
import com.eischet.janitor.api.errors.compiler.ScriptDiagnostic
import com.eischet.janitor.api.scopes.ScriptBindings
import com.eischet.janitor.api.types.JanitorObject
import com.eischet.janitor.api.types.builtin.JMap
import com.eischet.janitor.api.types.builtin.JNull
import com.eischet.janitor.api.types.functions.JCallArgs
import com.eischet.janitor.idea.JanitorManifestResolver
import com.eischet.janitor.runtime.BaseRuntime
import com.eischet.janitor.tooling.JanitorCompletions
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFile

/**
 * What Janitor itself knows about a script, for the editor: its problems and what may be written at a position.
 * Scripts are only compiled here, never run; only `*.d.jan` manifests are evaluated, as for the documentation.
 */
@Service(Service.Level.PROJECT)
class JanitorToolingService(private val project: Project) {
    private val runtime by lazy {
        object : BaseRuntime(IdeScriptingEnvironment(project) { message -> LOG.info(message) }) {
            override fun print(process: JanitorScriptProcess, args: JCallArgs): JanitorObject = JNull.NULL
        }
    }

    // reads the dispatchers of all built-in types once, so it is kept
    private val completions by lazy { JanitorCompletions(runtime) }

    /** The syntax and compiler errors of a script. */
    fun diagnostics(source: String): List<ScriptDiagnostic> =
        try {
            runtime.checkCompile("editor", source).diagnostics
        } catch (e: JanitorCompilerException) {
            listOf(ScriptDiagnostic.error(e.message ?: "cannot compile this script"))
        }

    /** The lines on which breakpoints are possible, starting at 1; empty if the script does not compile. */
    fun statementLines(document: Document): Set<Int> {
        val stamp = document.modificationStamp
        document.getUserData(LINES)?.takeIf { it.first == stamp }?.let { return it.second }
        val lines = try {
            runtime.checkCompile("editor", document.text).statementLines.toSet()
        } catch (_: JanitorCompilerException) {
            emptySet()
        }
        document.putUserData(LINES, stamp to lines)
        return lines
    }

    /** What may be written at an offset of a script, including the globals that the manifests next to the file declare. */
    fun complete(source: String, offset: Int, file: VirtualFile?): List<JanitorCompletions.Completion> {
        val position = StringUtil.offsetToLineColumn(source, offset) ?: return emptyList()
        return completions.complete(source, position.line + 1, position.column, manifestGlobals(file))
    }

    private fun manifestGlobals(file: VirtualFile?): List<ScriptBindings.Declaration> {
        val manifest = JanitorManifestResolver.resolveForFile(project, file) { }
        val globals = manifest.get(Janitor.string("globals")) as? JMap ?: return emptyList()
        return globals.janitorGetHostValue().map { (name, entry) ->
            val doc = (entry as? JMap)?.get(Janitor.string("doc"))
            val help = if (doc == null || doc === JNull.NULL) "" else doc.janitorToString()
            ScriptBindings.Declaration(name.janitorToString(), "", null, help)
        }
    }

    private companion object {
        private val LINES = Key.create<Pair<Long, Set<Int>>>("janitor.statementLines")
        private val LOG = logger<JanitorToolingService>()
    }
}
