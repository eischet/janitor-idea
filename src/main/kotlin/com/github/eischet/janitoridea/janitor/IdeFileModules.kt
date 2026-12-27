package com.github.eischet.janitoridea.janitor

import com.eischet.janitor.api.JanitorScriptProcess
import com.eischet.janitor.api.modules.JanitorModule
import com.eischet.janitor.api.modules.ModuleResolver
import com.eischet.janitor.standalone.repl.FileModuleResolver
import com.intellij.openapi.project.Project
import java.nio.file.InvalidPathException
import java.nio.file.Path

/**
 * Finds `import "name" as x;` in files, like the standalone interpreter. Only where the importing code does not come from
 * a file, as in the REPL, relative names start at [directory] or the project, not at the working directory of the IDE.
 */
class IdeFileModules(private val project: Project) : ModuleResolver {
    private val files = FileModuleResolver(
        FileModuleResolver.defaultSearchPath(
            emptyList(), System.getenv(FileModuleResolver.SEARCH_PATH_VARIABLE), Path.of(System.getProperty("user.home"))
        )
    )

    @Volatile
    var directory: Path? = null

    override fun resolveModuleByStringName(process: JanitorScriptProcess, name: String): JanitorModule? =
        files.resolveModuleByStringName(process, if (isFromFile(process)) name else absolute(name))

    private fun isFromFile(process: JanitorScriptProcess): Boolean = process.currentLocation?.module?.origin != null

    private fun absolute(name: String): String {
        if (RELATIVE.none { name.startsWith(it) }) {
            return name
        }
        val base = directory ?: project.basePath?.let { Path.of(it) } ?: return name
        return try {
            base.resolve(name).normalize().toString()
        } catch (_: InvalidPathException) {
            name // the resolver reports it
        }
    }

    private companion object {
        private val RELATIVE = listOf("./", "../", ".\\", "..\\")
    }
}
