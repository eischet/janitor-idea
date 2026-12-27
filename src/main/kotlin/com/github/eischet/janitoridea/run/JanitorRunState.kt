package com.github.eischet.janitoridea.run

import com.github.eischet.janitoridea.debug.JanitorDebugProcess
import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionResult
import com.intellij.execution.Executor
import com.intellij.execution.configurations.RunProfile
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RunnerSettings
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.filters.TextConsoleBuilderFactory
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.GenericProgramRunner
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.runners.RunContentBuilder
import com.intellij.execution.ui.RunContentDescriptor
import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugProcessStarter
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerManager
import java.nio.file.Path

/** Prepares a run; the script starts when the platform calls startNotify, after the console and the debugger are connected. */
class JanitorRunState(private val project: Project, private val script: Path) : RunProfileState {
    override fun execute(executor: Executor?, runner: ProgramRunner<*>): ExecutionResult {
        val console = TextConsoleBuilderFactory.getInstance().createBuilder(project).console
        val handler = JanitorProcessHandler(project, script)
        console.attachToProcess(handler)
        return DefaultExecutionResult(console, handler)
    }
}

class JanitorProgramRunner : GenericProgramRunner<RunnerSettings>() {
    override fun getRunnerId(): String = "JanitorScriptRunner"

    override fun canRun(executorId: String, profile: RunProfile): Boolean =
        profile is JanitorRunConfiguration && (executorId == DefaultRunExecutor.EXECUTOR_ID || executorId == DefaultDebugExecutor.EXECUTOR_ID)

    override fun doExecute(state: RunProfileState, environment: ExecutionEnvironment): RunContentDescriptor? {
        // the script and the files it imports are read from disk
        WriteIntentReadAction.run { FileDocumentManager.getInstance().saveAllDocuments() }
        val result = state.execute(environment.executor, this) ?: return null
        if (environment.executor.id != DefaultDebugExecutor.EXECUTOR_ID) {
            return RunContentBuilder(result, environment).showRunContent(environment.contentToReuse)
        }
        val configuration = environment.runProfile as JanitorRunConfiguration
        return XDebuggerManager.getInstance(environment.project).newSessionBuilder(object : XDebugProcessStarter() {
            override fun start(session: XDebugSession): XDebugProcess = JanitorDebugProcess(
                session, result.processHandler as JanitorProcessHandler, result.executionConsole, configuration.pauseOnErrors
            )
        }).environment(environment).startSession().runContentDescriptor
    }
}
