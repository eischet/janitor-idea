package com.github.eischet.janitoridea.debug

import com.github.eischet.janitoridea.janitor.JanitorToolingService
import com.github.eischet.janitoridea.language.JanitorFileType
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileFactory
import com.intellij.util.LocalTimeCounter
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.breakpoints.XLineBreakpointType
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProviderBase

class JanitorLineBreakpointType :
    XLineBreakpointType<XBreakpointProperties<*>>("janitor-line", "Janitor Line Breakpoints") {

    override fun createBreakpointProperties(file: VirtualFile, line: Int): XBreakpointProperties<*>? = null

    override fun canPutAt(file: VirtualFile, line: Int, project: Project): Boolean {
        if (file.fileType !is JanitorFileType) {
            return false
        }
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return false
        val lines = project.service<JanitorToolingService>().statementLines(document)
        // while the script does not compile, nobody knows; Janitor moves the breakpoint to the next statement then
        return lines.isEmpty() || line + 1 in lines
    }

    override fun getEditorsProvider(
        breakpoint: XLineBreakpoint<XBreakpointProperties<*>>, project: Project
    ): XDebuggerEditorsProvider = JanitorEditorsProvider
}

/** The editor for conditions, watches and expressions to evaluate. */
object JanitorEditorsProvider : XDebuggerEditorsProviderBase() {
    override fun getFileType(): FileType = JanitorFileType.INSTANCE

    override fun createExpressionCodeFragment(project: Project, text: String, context: PsiElement?, isPhysical: Boolean): PsiFile =
        PsiFileFactory.getInstance(project).createFileFromText(
            "expression.janitor", JanitorFileType.INSTANCE, text, LocalTimeCounter.currentTime(), isPhysical
        )
}
