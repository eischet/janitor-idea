package com.github.eischet.janitoridea.language

import com.eischet.janitor.api.errors.compiler.ScriptDiagnostic
import com.github.eischet.janitoridea.janitor.JanitorToolingService
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.components.service
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement

/** Marks the problems that Janitor's own compiler finds, so the editor shows the same errors that running the script would. */
class JanitorDiagnosticsAnnotator : Annotator, DumbAware {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element !is JanitorFile) {
            return
        }
        val source = element.text
        for (diagnostic in element.project.service<JanitorToolingService>().diagnostics(source)) {
            val severity = when (diagnostic.severity()) {
                ScriptDiagnostic.Severity.ERROR -> HighlightSeverity.ERROR
                ScriptDiagnostic.Severity.WARNING -> HighlightSeverity.WARNING
            }
            val builder = holder.newAnnotation(severity, diagnostic.message())
            val range = rangeOf(diagnostic, source)
            if (range == null) {
                builder.fileLevel().create()
            } else {
                builder.range(range).create()
            }
        }
    }

    // null if Janitor does not know the position
    private fun rangeOf(diagnostic: ScriptDiagnostic, source: String): TextRange? {
        if (diagnostic.line() < 1 || source.isEmpty()) {
            return null
        }
        val start = offsetOf(source, diagnostic.line(), diagnostic.column())
        val end = offsetOf(source, diagnostic.endLine(), diagnostic.endColumn())
        return when {
            end > start -> TextRange(start, end)
            // a problem at the end of the script has nothing to cover but the last character
            start >= source.length -> TextRange(source.length - 1, source.length)
            else -> TextRange(start, start + 1)
        }
    }

    private fun offsetOf(source: String, line: Int, column: Int): Int {
        val offset = StringUtil.lineColToOffset(source, line - 1, column)
        return if (offset < 0) source.length else minOf(offset, source.length)
    }
}
