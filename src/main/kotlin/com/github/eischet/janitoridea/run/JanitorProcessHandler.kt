package com.github.eischet.janitoridea.run

import com.eischet.janitor.api.JanitorScriptProcess
import com.eischet.janitor.api.ScriptDebugger
import com.eischet.janitor.api.errors.compiler.JanitorCompilerException
import com.eischet.janitor.api.errors.runtime.JanitorCancelledException
import com.eischet.janitor.api.errors.runtime.JanitorNativeException
import com.eischet.janitor.api.errors.runtime.JanitorRuntimeException
import com.eischet.janitor.api.types.JanitorObject
import com.eischet.janitor.api.types.builtin.JNull
import com.eischet.janitor.api.types.functions.JCallArgs
import com.eischet.janitor.runtime.BaseRuntime
import com.github.eischet.janitoridea.janitor.IdeScriptingEnvironment
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean

/** A run of a script inside the IDE, which looks like an operating system process to the platform. */
class JanitorProcessHandler(private val project: Project, private val script: Path) : ProcessHandler() {
    private val cancelled = AtomicBoolean()

    @Volatile
    private var thread: Thread? = null

    /** Set before the run starts, to debug it. */
    @Volatile
    var debugger: ScriptDebugger? = null

    override fun startNotify() {
        super.startNotify()
        // not a pooled thread: stopping interrupts it
        thread = Thread({
            var exitCode = 1
            try {
                exitCode = runScript()
            } finally {
                write("\nScript finished with exit code $exitCode\n", ProcessOutputTypes.SYSTEM)
                notifyProcessTerminated(exitCode)
            }
        }, "Janitor script ${script.fileName}").apply {
            isDaemon = true
            contextClassLoader = JanitorProcessHandler::class.java.classLoader // libraries of the modules look for their services there
            start()
        }
    }

    private fun runScript(): Int {
        try {
            // the same form of the path that Janitor uses for imported files, so breakpoints find both
            val file = script.toRealPath()
            val runtime = object : BaseRuntime(IdeScriptingEnvironment(project) { write(it + "\n", ProcessOutputTypes.STDERR) }) {
                override fun print(process: JanitorScriptProcess, args: JCallArgs): JanitorObject {
                    write(args.list.joinToString(" ") { it.janitorToString() } + "\n", ProcessOutputTypes.STDOUT)
                    return JNull.NULL
                }
            }
            runtime.compile(file.fileName.toString(), Files.readString(file), file.toString()).run(runtime) { process ->
                process.setCancellation(cancelled)
                debugger?.let { process.setDebugger(it) }
            }
            return 0
        } catch (_: JanitorCancelledException) {
            write("Stopped\n", ProcessOutputTypes.SYSTEM)
        } catch (e: IOException) {
            write("Cannot read $script: ${e.message}\n", ProcessOutputTypes.STDERR)
        } catch (e: Throwable) {
            // the message of a script error is a traceback of the script; the Java one only tells more about host code
            val expected = e is JanitorCompilerException || e is JanitorRuntimeException && e !is JanitorNativeException
            write((if (expected) "Error: ${e.message}" else e.stackTraceToString()) + "\n", ProcessOutputTypes.STDERR)
        }
        return 1
    }

    private fun write(text: String, type: Key<*>) = notifyTextAvailable(text, type)

    override fun destroyProcessImpl() {
        cancelled.set(true)
        val running = thread
        if (running == null) {
            notifyProcessTerminated(1)
        } else {
            running.interrupt() // it may be waiting, e.g. for a server
        }
    }

    // there is nothing that could go on without the IDE
    override fun detachProcessImpl() = destroyProcessImpl()

    override fun detachIsDefault(): Boolean = false

    override fun getProcessInput(): OutputStream? = null
}
