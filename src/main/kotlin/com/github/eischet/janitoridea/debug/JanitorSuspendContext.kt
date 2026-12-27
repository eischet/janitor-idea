package com.github.eischet.janitoridea.debug

import com.eischet.janitor.api.errors.compiler.JanitorCompilerException
import com.eischet.janitor.api.errors.runtime.JanitorRuntimeException
import com.eischet.janitor.api.types.JanitorObject
import com.eischet.janitor.api.types.builtin.JBinary
import com.eischet.janitor.api.types.builtin.JBool
import com.eischet.janitor.api.types.builtin.JDate
import com.eischet.janitor.api.types.builtin.JDateTime
import com.eischet.janitor.api.types.builtin.JDuration
import com.eischet.janitor.api.types.builtin.JFloat
import com.eischet.janitor.api.types.builtin.JInt
import com.eischet.janitor.api.types.builtin.JList
import com.eischet.janitor.api.types.builtin.JMap
import com.eischet.janitor.api.types.builtin.JNull
import com.eischet.janitor.api.types.builtin.JRegex
import com.eischet.janitor.api.types.builtin.JSet
import com.eischet.janitor.api.types.builtin.JString
import com.eischet.janitor.api.types.dispatch.HasDispatcher
import com.eischet.janitor.api.types.functions.JCallable
import com.eischet.janitor.lang.JanitorLexer
import com.eischet.janitor.runtime.PausedScript
import com.eischet.janitor.runtime.PausedScript.VariableKind
import com.github.eischet.janitoridea.language.psi.JanitorTokenSets
import com.github.eischet.janitoridea.lexer.JanitorTokenTypes
import com.intellij.icons.AllIcons
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.util.elementType
import com.intellij.ui.ColoredTextContainer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator
import com.intellij.xdebugger.frame.ImmediateFullValueEvaluator
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XExecutionStack
import com.intellij.xdebugger.frame.XNamedValue
import com.intellij.xdebugger.frame.XStackFrame
import com.intellij.xdebugger.frame.XSuspendContext
import com.intellij.xdebugger.frame.XValueChildrenList
import com.intellij.xdebugger.frame.XValueGroup
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.frame.presentation.XNumericValuePresentation
import com.intellij.xdebugger.frame.presentation.XRegularValuePresentation
import com.intellij.xdebugger.frame.presentation.XStringValuePresentation
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** What the debugger shows of a script while it is paused. */
class JanitorSuspendContext(project: Project, val script: PausedScript) : XSuspendContext() {
    private val stack = JanitorExecutionStack(project, script)

    override fun getActiveExecutionStack(): XExecutionStack = stack
}

private class JanitorExecutionStack(project: Project, script: PausedScript) : XExecutionStack(script.processName) {
    private val frames = script.stack.map { JanitorStackFrame(project, script, it) }

    override fun getTopFrame(): XStackFrame = frames.first()

    override fun computeStackFrames(firstFrameIndex: Int, container: XStackFrameContainer) =
        container.addStackFrames(frames.drop(firstFrameIndex), true)
}

/**
 * Everything that asks the paused script waits for its thread. That must not happen on the UI thread, which the script itself
 * may be waiting for in a call of `ide`.
 */
private fun ask(onError: (String) -> Unit, question: () -> Unit) {
    AppExecutorUtil.getAppExecutorService().execute {
        try {
            question()
        } catch (e: JanitorCompilerException) {
            onError(e.message.orEmpty())
        } catch (e: JanitorRuntimeException) {
            onError(e.message.orEmpty())
        } catch (_: IllegalStateException) {
            onError("The script is running")
        }
    }
}

class JanitorStackFrame(private val project: Project, private val script: PausedScript, private val frame: PausedScript.Frame) : XStackFrame() {
    private val position: XSourcePosition? = frame.location.module.origin?.let { origin ->
        try {
            LocalFileSystem.getInstance().findFileByNioFile(Path.of(origin))
        } catch (_: InvalidPathException) {
            null
        }
    }?.let { XDebuggerUtil.getInstance().createPosition(it, frame.location.line - 1) }

    override fun getSourcePosition(): XSourcePosition? = position

    // the same function at another line: the tree of variables stays expanded after a step
    override fun getEqualityObject(): Any = listOf(frame.name, frame.location.module.name, script.stack.size - frame.index)

    override fun customizePresentation(component: ColoredTextContainer) {
        component.append(frame.name, SimpleTextAttributes.REGULAR_ATTRIBUTES)
        component.append(", ${frame.location.module.name}:${frame.location.line}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
        component.setIcon(AllIcons.Debugger.Frame)
    }

    // Janitor evaluates where the script is, not in the functions that called it
    override fun getEvaluator(): XDebuggerEvaluator? = if (frame.index == 0) JanitorEvaluator(script) else null

    override fun computeChildren(node: XCompositeNode) = ask(node::setErrorMessage) {
        val variables = script.getVariables(frame)
        val children = XValueChildrenList()
        val error = script.error
        if (error != null && frame.index == 0) {
            children.addTopValue(ErrorValue(error))
        }
        // at the top level of a script, everything is global
        val direct = if (VariableKind.LOCAL in variables || frame.index < script.stack.size - 1) VariableKind.LOCAL else VariableKind.GLOBAL
        variables[direct]?.forEach { (name, value) -> children.add(JanitorValue(name, script, value, name)) }
        variables.filterKeys { it != direct }.forEach { (kind, values) -> children.addBottomGroup(VariableGroup(kind, script, values)) }
        node.addChildren(children, true)
    }
}

private class VariableGroup(kind: VariableKind, private val script: PausedScript, private val values: Map<String, JanitorObject>) :
    XValueGroup(kind.name.lowercase().replaceFirstChar(Char::uppercase)) {

    override fun computeChildren(node: XCompositeNode) {
        val children = XValueChildrenList(values.size)
        values.forEach { (name, value) -> children.add(JanitorValue(name, script, value, name)) }
        node.addChildren(children, true)
    }
}

private class ErrorValue(private val error: Throwable) : XNamedValue("error") {
    override fun computePresentation(node: XValueNode, place: XValuePlace) =
        node.setPresentation(AllIcons.General.Error, XRegularValuePresentation(error.message ?: error.toString(), null), false)
}

/** A value of the script; [expression] is what to write to get it, if that is known. */
class JanitorValue(name: String, private val script: PausedScript, private val value: JanitorObject, private val expression: String? = null) :
    XNamedValue(name) {

    override fun getEvaluationExpression(): String? = expression

    override fun computePresentation(node: XValueNode, place: XValuePlace) =
        ask({ node.setPresentation(AllIcons.General.Error, XRegularValuePresentation(it, null), false) }) {
            val text = script.getText(value)
            val presentation = when (value.janitorUnpack()) {
                is JString -> XStringValuePresentation(text)
                is JInt, is JFloat -> XNumericValuePresentation(text)
                else -> XRegularValuePresentation(text, value.janitorClassName())
            }
            if (text.length > XValueNode.MAX_VALUE_LENGTH) {
                node.setFullValueEvaluator(ImmediateFullValueEvaluator(text))
            }
            node.setPresentation(AllIcons.Debugger.Value, presentation, hasContents())
        }

    private fun hasContents(): Boolean = when (val object_ = value.janitorUnpack()) {
        is JList -> object_.size() > 0
        is JMap -> object_.size() > 0
        is JSet -> object_.size() > 0
        is JString, is JInt, is JFloat, is JBool, is JNull, is JBinary, is JRegex, is JDate, is JDateTime, is JDuration, is JCallable -> false
        else -> object_ is HasDispatcher<*>
    }

    override fun computeChildren(node: XCompositeNode) = ask(node::setErrorMessage) {
        addChildren(node, script.getContents(value).entries.toList(), 0)
    }

    private fun addChildren(node: XCompositeNode, entries: List<Map.Entry<String, JanitorObject>>, from: Int) {
        val to = minOf(from + XCompositeNode.MAX_CHILDREN_TO_SHOW, entries.size)
        val children = XValueChildrenList()
        entries.subList(from, to).forEach { (name, value) -> children.add(JanitorValue(name, script, value)) }
        node.addChildren(children, to == entries.size)
        if (to < entries.size) {
            node.tooManyChildren(entries.size - to) { addChildren(node, entries, to) }
        }
    }
}

private class JanitorEvaluator(private val script: PausedScript) : XDebuggerEvaluator() {
    override fun evaluate(expression: String, callback: XEvaluationCallback, expressionPosition: XSourcePosition?) =
        ask(callback::errorOccurred) {
            callback.evaluated(JanitorValue("result", script, script.evaluate(expression).result, expression))
        }

    // under the mouse: a name or a chain of names, never a call
    override fun getExpressionRangeAtOffset(project: Project, document: Document, offset: Int, sideEffectsAllowed: Boolean): TextRange? {
        val element = PsiDocumentManager.getInstance(project).getPsiFile(document)?.findElementAt(offset) ?: return null
        if (!JanitorTokenSets.isIdentifier(element.elementType) || PsiTreeUtil.nextVisibleLeaf(element)?.elementType == CALL) {
            return null
        }
        var start = element
        while (true) {
            val dot = PsiTreeUtil.prevVisibleLeaf(start)?.takeIf { it.elementType == DOT } ?: break
            start = PsiTreeUtil.prevVisibleLeaf(dot)?.takeIf { JanitorTokenSets.isIdentifier(it.elementType) } ?: return null
        }
        return TextRange(start.textRange.startOffset, element.textRange.endOffset)
    }

    private companion object {
        private val DOT = JanitorTokenTypes.get(JanitorLexer.DOT)
        private val CALL = JanitorTokenTypes.get(JanitorLexer.LPAREN)
    }
}
