package com.github.eischet.janitoridea

import com.github.eischet.janitoridea.debug.JanitorDebugProcess
import com.github.eischet.janitoridea.debug.JanitorLineBreakpointType
import com.github.eischet.janitoridea.debug.JanitorStackFrame
import com.github.eischet.janitoridea.run.JanitorConfigurationType
import com.github.eischet.janitoridea.run.JanitorRunConfiguration
import com.intellij.execution.Executor
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.impl.ConsoleViewImpl
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.ui.RunContentDescriptor
import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess
import com.intellij.psi.PsiManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerManager
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.breakpoints.SuspendPolicy
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XDebuggerTreeNodeHyperlink
import com.intellij.xdebugger.frame.XFullValueEvaluator
import com.intellij.xdebugger.frame.XValue
import com.intellij.xdebugger.frame.XValueChildrenList
import com.intellij.xdebugger.frame.XValueContainer
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.frame.presentation.XValuePresentation
import com.intellij.ui.SimpleTextAttributes
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import javax.swing.Icon

/** Runs and debugs real scripts through the run configuration. */
class JanitorDebuggerTest : BasePlatformTestCase() {
    private lateinit var directory: Path
    private val output = StringBuffer()
    private val runs = ArrayList<ProcessHandler>()
    private val consoles = ArrayList<Disposable>() // without a window, nobody else disposes them

    override fun setUp() {
        super.setUp()
        directory = Files.createTempDirectory("janitor").toRealPath()
        VfsRootAccess.allowRootAccess(testRootDisposable, directory.toString())
    }

    override fun tearDown() {
        try {
            runs.filter { !it.isProcessTerminated }.forEach { it.destroyProcess() }
            runs.forEach(::waitForEnd)
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
            consoles.forEach(Disposer::dispose)
            val manager = XDebuggerManager.getInstance(project).breakpointManager
            WriteAction.run<RuntimeException> { manager.getBreakpoints(type()).toList().forEach(manager::removeBreakpoint) }
            directory.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    private fun type() = XDebuggerUtil.getInstance().findBreakpointType(JanitorLineBreakpointType::class.java)

    private fun file(name: String, text: String): VirtualFile {
        val path = directory.resolve(name)
        Files.createDirectories(path.parent)
        Files.writeString(path, text)
        return LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path)!!
    }

    private fun waitUntil(what: String, condition: () -> Boolean) = PlatformTestUtil.waitWithEventsDispatching({ "$what; output: $output" }, condition, 15)

    private fun waitForEnd(handler: ProcessHandler) = waitUntil("the script did not end") { handler.isProcessTerminated }

    private fun breakAt(file: VirtualFile, line: Int): XLineBreakpoint<XBreakpointProperties<*>> = WriteAction.compute<XLineBreakpoint<XBreakpointProperties<*>>, RuntimeException> {
        XDebuggerManager.getInstance(project).breakpointManager.addLineBreakpoint(type(), file.url, line - 1, null)
    }

    private fun start(executor: Executor, script: VirtualFile, pauseOnErrors: Boolean = false): ProcessHandler {
        val type = JanitorConfigurationType.getInstance()
        val configuration = JanitorRunConfiguration(project, type, script.name)
        configuration.script = script.path
        configuration.pauseOnErrors = pauseOnErrors
        configuration.checkConfiguration()
        val started = CompletableFuture<RunContentDescriptor>()
        val environment = ExecutionEnvironmentBuilder.create(executor, configuration).build(object : ProgramRunner.Callback {
            override fun processStarted(descriptor: RunContentDescriptor) {
                consoles.add(descriptor)
                descriptor.processHandler!!.addProcessListener(object : ProcessListener {
                    override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                        output.append(event.text)
                    }
                })
                started.complete(descriptor)
            }
        })
        environment.runner.execute(environment)
        waitUntil("the run did not start") { started.isDone }
        return started.get().processHandler!!.also(runs::add)
    }

    private fun debug(script: VirtualFile, pauseOnErrors: Boolean = false): XDebugSession {
        val handler = start(DefaultDebugExecutor.getDebugExecutorInstance(), script, pauseOnErrors)
        val session = XDebuggerManager.getInstance(project).debugSessions.single { it.debugProcess.processHandler === handler }
        consoles.add(session.consoleView)
        return session
    }

    private fun XDebugSession.expectPauseAt(file: VirtualFile, line: Int) {
        waitUntil("the script did not pause at ${file.name}:$line but at $currentPosition") {
            isSuspended && currentPosition?.line == line - 1 && currentPosition?.file == file
        }
    }

    private fun children(container: XValueContainer): XValueChildrenList {
        val result = CompletableFuture<XValueChildrenList>()
        container.computeChildren(object : XCompositeNode {
            override fun addChildren(children: XValueChildrenList, last: Boolean) {
                result.complete(children)
            }

            override fun tooManyChildren(remaining: Int) = Unit
            override fun setAlreadySorted(alreadySorted: Boolean) = Unit
            override fun setErrorMessage(errorMessage: String) {
                result.completeExceptionally(AssertionError(errorMessage))
            }

            override fun setErrorMessage(errorMessage: String, link: XDebuggerTreeNodeHyperlink?) = setErrorMessage(errorMessage)
            override fun setMessage(message: String, icon: Icon?, attributes: SimpleTextAttributes, link: XDebuggerTreeNodeHyperlink?) = Unit
        })
        waitUntil("no children") { result.isDone }
        return result.get()
    }

    private fun variables(container: XValueContainer): Map<String, XValue> = children(container).let { list ->
        (0 until list.size()).associate { list.getName(it) to list.getValue(it) }
    }

    private fun text(value: XValue): String {
        val result = CompletableFuture<String>()
        value.computePresentation(object : XValueNode {
            override fun setPresentation(icon: Icon?, type: String?, value: String, hasChildren: Boolean) {
                result.complete(value)
            }

            override fun setPresentation(icon: Icon?, presentation: XValuePresentation, hasChildren: Boolean) {
                val text = StringBuilder()
                presentation.renderValue(object : XValuePresentation.XValueTextRenderer {
                    override fun renderValue(value: String) { text.append(value) }
                    override fun renderStringValue(value: String) { text.append('"').append(value).append('"') }
                    override fun renderNumericValue(value: String) { text.append(value) }
                    override fun renderKeywordValue(value: String) { text.append(value) }
                    override fun renderValue(value: String, key: com.intellij.openapi.editor.colors.TextAttributesKey) { text.append(value) }
                    override fun renderStringValue(value: String, additionalSpecialCharsToHighlight: String?, maxLength: Int) { text.append('"').append(value).append('"') }
                    override fun renderComment(comment: String) = Unit
                    override fun renderSpecialSymbol(symbol: String) { text.append(symbol) }
                    override fun renderError(error: String) { text.append(error) }
                })
                result.complete(text.toString())
            }

            override fun setFullValueEvaluator(fullValueEvaluator: XFullValueEvaluator) = Unit
        }, XValuePlace.TREE)
        waitUntil("no presentation") { result.isDone }
        return result.get()
    }

    private fun evaluate(session: XDebugSession, expression: String): String {
        val result = CompletableFuture<Any>()
        session.currentStackFrame!!.evaluator!!.evaluate(expression, object : XDebuggerEvaluator.XEvaluationCallback {
            override fun evaluated(value: XValue) {
                result.complete(value)
            }

            override fun errorOccurred(message: String) {
                result.complete("error: $message")
            }
        }, null)
        waitUntil("no result") { result.isDone }
        return result.get().let { if (it is XValue) text(it) else it.toString() }
    }

    // ---- running

    fun testRun() {
        file("lib/tools.janitor", "function twice(x) { return x * 2; }\n")
        val handler = start(DefaultRunExecutor.getRunExecutorInstance(), file("main.janitor", "import \"./lib/tools\" as tools;\nprint(\"a\", tools.twice(21));\n"))
        waitForEnd(handler)
        assertEquals(output.toString(), 0, handler.exitCode)
        assertTrue(output.toString(), output.contains("a 42\n"))
    }

    fun testRunThatFails() {
        val handler = start(DefaultRunExecutor.getRunExecutorInstance(), file("main.janitor", "print(1 / 0);\n"))
        waitForEnd(handler)
        assertEquals(1, handler.exitCode)
        assertTrue(output.toString(), output.contains("Error: "))
        assertFalse("no Java stack trace: $output", output.contains("\tat "))
    }

    fun testStopAnEndlessLoop() {
        val handler = start(DefaultRunExecutor.getRunExecutorInstance(), file("main.janitor", "print(\"go\");\ni = 0;\nwhile (true) { i = i + 1; }\n"))
        waitUntil("the script did not start") { output.contains("go") }
        handler.destroyProcess()
        waitForEnd(handler)
        assertTrue(output.toString(), output.contains("Stopped"))
    }

    fun testConfigurationFromTheFile() {
        val script = file("main.janitor", "a = 1;\n")
        val psi = PsiManager.getInstance(project).findFile(script)!!
        val settings = ConfigurationContext(psi).configurationsFromContext!!.single().configurationSettings
        assertEquals("main.janitor", settings.name)
        assertEquals(script.path, (settings.configuration as JanitorRunConfiguration).script)
        myFixture.openFileInEditor(script)
        assertTrue(myFixture.findAllGutters().any { it.icon === AllIcons.RunConfigurations.TestState.Run })
    }

    // ---- debugging

    fun testWhereBreakpointsArePossible() {
        val script = file("main.janitor", "a = 1;\n\n// comment\nb = 2;\n")
        assertEquals(listOf(true, false, false, true), (0..3).map { type().canPutAt(script, it, project) })
    }

    fun testBreakpointVariablesAndEvaluation() {
        val script = file("main.janitor", "list = [1, \"two\"];\nfunction f(x) {\n  y = x + 1;\n  return y;\n}\nprint(f(4));\n")
        breakAt(script, 4)
        val session = debug(script)
        session.expectPauseAt(script, 4)
        val frame = session.currentStackFrame!!
        assertEquals(mapOf("x" to "4", "y" to "5"), variables(frame).mapValues { text(it.value) })
        val global = variables(children(frame).bottomGroups.single { it.name == "Global" })
        assertEquals(mapOf("0" to "1", "1" to "\"two\""), variables(global.getValue("list")).mapValues { text(it.value) })
        assertEquals("50", evaluate(session, "x * 10 + y * 2"))
        assertTrue(evaluate(session, "nope").startsWith("error: "))
        val stack = CompletableFuture<List<JanitorStackFrame>>()
        session.suspendContext!!.activeExecutionStack!!.computeStackFrames(1, object : com.intellij.xdebugger.frame.XExecutionStack.XStackFrameContainer {
            override fun addStackFrames(frames: List<com.intellij.xdebugger.frame.XStackFrame>, last: Boolean) {
                stack.complete(frames.map { it as JanitorStackFrame })
            }

            override fun errorOccurred(message: String) = fail(message)
        })
        assertEquals(5, stack.get().single().sourcePosition!!.line)
        assertTrue("list" in variables(stack.get().single()))
        session.resume()
        waitForEnd(session.debugProcess.processHandler)
        assertTrue(output.toString(), output.contains("5\n"))
    }

    fun testBreakpointsTellFilesOfTheSameNameApart() {
        val a = file("a/util.janitor", "x = 1;\n")
        file("b/util.janitor", "x = 2;\n")
        val script = file("main.janitor", "import \"./b/util\" as b;\nimport \"./a/util\" as a;\nprint(a.x, b.x);\n")
        breakAt(a, 1)
        val session = debug(script)
        session.expectPauseAt(a, 1)
        session.resume()
        waitForEnd(session.debugProcess.processHandler)
        assertTrue(output.toString(), output.contains("1 2\n"))
    }

    fun testConditionAndStepping() {
        val script = file("main.janitor", "function f(x) {\n  return x;\n}\nfor (i from 1 to 5) {\n  a = i;\n  b = f(a);\n  c = b;\n}\n")
        breakAt(script, 5).conditionExpression = XDebuggerUtil.getInstance().createExpression("i == 3", null, null, com.intellij.xdebugger.evaluation.EvaluationMode.EXPRESSION)
        val session = debug(script)
        session.expectPauseAt(script, 5)
        assertEquals("3", evaluate(session, "i"))
        session.stepOver(false)
        session.expectPauseAt(script, 6)
        session.stepInto()
        session.expectPauseAt(script, 2)
        session.stepOut()
        session.expectPauseAt(script, 7)
        session.resume()
        waitForEnd(session.debugProcess.processHandler)
    }

    fun testBreakpointThatOnlyLogs() {
        val script = file("main.janitor", "for (i from 1 to 3) {\n  a = i;\n}\n")
        breakAt(script, 2).apply {
            suspendPolicy = SuspendPolicy.NONE
            setLogExpression("\"i=\" + i")
        }
        val session = debug(script)
        waitForEnd(session.debugProcess.processHandler)
        assertEquals(0, session.debugProcess.processHandler.exitCode)
        val console = session.consoleView as ConsoleViewImpl
        waitUntil("the log is missing: ${console.text}") {
            console.component
            console.flushDeferredText()
            listOf("i=1", "i=2", "i=3").all { it in console.text }
        }
    }

    fun testRunToCursorAndPauseAnEndlessLoop() {
        val script = file("main.janitor", "a = 1;\nb = 2;\nc = 3;\nwhile (true) {\n  a = a + 1;\n}\n")
        breakAt(script, 1)
        val session = debug(script)
        session.expectPauseAt(script, 1)
        session.runToPosition(XDebuggerUtil.getInstance().createPosition(script, 2)!!, false)
        session.expectPauseAt(script, 3)
        session.resume()
        waitUntil("the script did not go on") { !session.isSuspended }
        session.pause()
        waitUntil("the script did not pause in the loop") { session.isSuspended && session.currentPosition?.line in 3..4 }
        session.stop()
        waitForEnd(session.debugProcess.processHandler)
        assertTrue(output.toString(), output.contains("Stopped"))
    }

    fun testPauseOnErrors() {
        val script = file("main.janitor", "try {\n  a = 1 / 0;\n} catch (e) {\n  print(\"caught\");\n}\n")
        val session = debug(script, pauseOnErrors = true)
        session.expectPauseAt(script, 2)
        assertEquals("error", children(session.currentStackFrame!!).topValues.single().name)
        session.resume()
        waitForEnd(session.debugProcess.processHandler)
        assertTrue(output.toString(), output.contains("caught"))
        assertInstanceOf(session.debugProcess, JanitorDebugProcess::class.java)
    }
}
