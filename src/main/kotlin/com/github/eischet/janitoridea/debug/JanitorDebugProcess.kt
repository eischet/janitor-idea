package com.github.eischet.janitoridea.debug

import com.eischet.janitor.api.errors.compiler.JanitorCompilerException
import com.eischet.janitor.api.errors.runtime.JanitorRuntimeException
import com.eischet.janitor.api.scopes.Location
import com.eischet.janitor.runtime.DebugSession
import com.eischet.janitor.runtime.PausedScript
import com.github.eischet.janitoridea.run.JanitorProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.ui.ExecutionConsole
import com.intellij.openapi.ui.MessageType
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider
import com.intellij.xdebugger.frame.XSuspendContext
import java.io.IOException

private typealias LineBreakpoint = XLineBreakpoint<XBreakpointProperties<*>>

/**
 * Connects the IDE's debugger with Janitor's [DebugSession]. The session tells on the thread of the script that it paused;
 * the script then waits until the user goes on.
 */
class JanitorDebugProcess(
    session: XDebugSession,
    private val handler: JanitorProcessHandler,
    private val console: ExecutionConsole,
    pauseOnErrors: Boolean
) : XDebugProcess(session) {

    private val debugger = DebugSession(::paused)

    private val lock = Any()
    private val breakpoints = HashMap<String, MutableSet<LineBreakpoint>>() // by path; guarded by the lock
    private var cursor: Pair<String, Int>? = null // where "run to cursor" goes; guarded by the lock
    private var shown: PausedScript? = null // guarded by the lock
    private val waiting = ArrayDeque<PausedScript>() // scripts that paused while another one is shown; guarded by the lock

    init {
        debugger.setPauseOnErrors(pauseOnErrors)
        handler.debugger = debugger
        session.setPauseActionSupported(true)
    }

    override fun getEditorsProvider(): XDebuggerEditorsProvider = JanitorEditorsProvider

    override fun doGetProcessHandler(): ProcessHandler = handler

    override fun createConsole(): ExecutionConsole = console

    // ---- breakpoints

    private val breakpointHandler = object : XBreakpointHandler<LineBreakpoint>(JanitorLineBreakpointType::class.java) {
        override fun registerBreakpoint(breakpoint: LineBreakpoint) = change(breakpoint) { add(breakpoint) }

        override fun unregisterBreakpoint(breakpoint: LineBreakpoint, temporary: Boolean) = change(breakpoint) { remove(breakpoint) }

        private fun change(breakpoint: LineBreakpoint, action: MutableSet<LineBreakpoint>.() -> Unit) {
            val path = breakpoint.sourcePosition?.file?.let(::pathOf) ?: return
            synchronized(lock) {
                breakpoints.getOrPut(path) { LinkedHashSet() }.action()
                send(path)
            }
        }
    }

    override fun getBreakpointHandlers(): Array<XBreakpointHandler<*>> = arrayOf(breakpointHandler)

    // under the lock
    private fun send(path: String) {
        val lines = breakpoints[path].orEmpty().mapTo(ArrayList()) {
            DebugSession.Breakpoint(it.line + 1, it.conditionExpression?.expression?.takeIf(String::isNotBlank))
        }
        cursor?.takeIf { it.first == path }?.let { lines.add(DebugSession.Breakpoint(it.second)) }
        debugger.setBreakpointsByOrigin(path, lines)
    }

    // the path as Janitor knows it, see FileModuleResolver
    private fun pathOf(file: VirtualFile): String? = try {
        file.fileSystem.getNioPath(file)?.toRealPath()?.toString()
    } catch (_: IOException) {
        null
    }

    // ---- pausing

    // on the thread of the script
    private fun paused(script: PausedScript) {
        synchronized(lock) {
            cursor?.let {
                cursor = null
                send(it.first)
            }
            if (shown != null) {
                waiting.add(script)
                return
            }
            shown = script
        }
        show(script)
    }

    private fun show(script: PausedScript) {
        val context = JanitorSuspendContext(session.project, script)
        val breakpoint = if (script.reason == PausedScript.Reason.BREAKPOINT) breakpointAt(script.location) else null
        if (breakpoint == null) {
            session.positionReached(context)
            return
        }
        script.error?.let { session.reportMessage("The condition of the breakpoint failed: ${it.message}", MessageType.WARNING) }
        val log = breakpoint.logExpressionObject?.expression?.takeIf(String::isNotBlank)?.let { evaluateToText(script, it) }
        if (!session.breakpointReached(breakpoint, log, context)) {
            goOn(script) { it.resume() } // it only logs
        }
    }

    private fun evaluateToText(script: PausedScript, expression: String): String = try {
        script.getText(script.evaluate(expression).result)
    } catch (e: JanitorCompilerException) {
        "$expression: ${e.message}"
    } catch (e: JanitorRuntimeException) {
        "$expression: ${e.message}"
    }

    // Janitor moves a breakpoint to the next line with a statement
    private fun breakpointAt(location: Location): LineBreakpoint? {
        val lines = location.module.statementLocations.map { it.line }
        return synchronized(lock) {
            breakpoints[location.module.origin].orEmpty().firstOrNull { breakpoint ->
                lines.filter { it > breakpoint.line }.minOrNull() == location.line
            }
        }
    }

    // continues the script, and shows the next one that has paused meanwhile
    private fun goOn(script: PausedScript?, step: (PausedScript) -> Unit) {
        if (script == null) {
            return
        }
        val next = synchronized(lock) {
            if (script !== shown) {
                return
            }
            shown = waiting.removeFirstOrNull()
            shown
        }
        step(script)
        next?.let(::show)
    }

    private fun scriptOf(context: XSuspendContext?): PausedScript? =
        (context as? JanitorSuspendContext)?.script ?: synchronized(lock) { shown }

    // ---- commands

    override fun startPausing() = debugger.pause()

    override fun resume(context: XSuspendContext?) = goOn(scriptOf(context)) { it.resume() }

    override fun startStepOver(context: XSuspendContext?) = goOn(scriptOf(context)) { it.stepOver() }

    override fun startStepInto(context: XSuspendContext?) = goOn(scriptOf(context)) { it.stepInto() }

    override fun startStepOut(context: XSuspendContext?) = goOn(scriptOf(context)) { it.stepOut() }

    override fun runToPosition(position: XSourcePosition, context: XSuspendContext?) {
        pathOf(position.file)?.let { path ->
            synchronized(lock) {
                cursor = path to position.line + 1
                send(path)
            }
        }
        resume(context)
    }

    override fun stop() {
        handler.destroyProcess() // first, or else a paused script would go on
        debugger.close()
    }
}
