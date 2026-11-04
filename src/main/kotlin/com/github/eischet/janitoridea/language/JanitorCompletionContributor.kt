package com.github.eischet.janitoridea.language

import com.eischet.janitor.lang.JanitorLexer
import com.eischet.janitor.tooling.JanitorCompletions
import com.github.eischet.janitoridea.janitor.JanitorToolingService
import com.github.eischet.janitoridea.language.psi.JanitorTokenSets
import com.github.eischet.janitoridea.lexer.JanitorTokenTypes
import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.completion.util.ParenthesesInsertHandler
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.icons.AllIcons
import com.intellij.openapi.components.service
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.util.elementType
import com.intellij.util.ProcessingContext

/** Suggests what Janitor's [JanitorCompletions] knows: keywords, globals, the script's own names and members of the built-in types. */
class JanitorCompletionContributor : CompletionContributor() {
    init {
        extend(CompletionType.BASIC, PlatformPatterns.psiElement().withLanguage(JanitorLanguage), Provider())
    }

    private class Provider : CompletionProvider<CompletionParameters>() {
        override fun addCompletions(parameters: CompletionParameters, context: ProcessingContext, result: CompletionResultSet) {
            val type = parameters.position.elementType
            if (JanitorTokenSets.COMMENTS.contains(type) || JanitorTokenSets.STRINGS.contains(type) || type == REGEX) {
                return
            }
            val file = parameters.originalFile
            file.project.service<JanitorToolingService>()
                .complete(file.text, parameters.offset, file.virtualFile)
                .forEach { result.addElement(lookupElement(it)) }
        }

        private fun lookupElement(completion: JanitorCompletions.Completion): LookupElementBuilder {
            val name = completion.name()
            val signature = completion.signature()
            val element = LookupElementBuilder.create(name)
                .withIcon(
                    when (completion.kind()) {
                        JanitorCompletions.Kind.KEYWORD -> null
                        JanitorCompletions.Kind.FUNCTION -> AllIcons.Nodes.Function
                        JanitorCompletions.Kind.VARIABLE -> AllIcons.Nodes.Variable
                        JanitorCompletions.Kind.METHOD -> AllIcons.Nodes.Method
                        JanitorCompletions.Kind.PROPERTY -> AllIcons.Nodes.Property
                    }
                )
                .withBoldness(completion.kind() == JanitorCompletions.Kind.KEYWORD)
                .withTailText(signature.removePrefix(name), true)
                .withTypeText(completion.owners(), true)
            return when {
                !signature.endsWith(")") -> element
                signature.endsWith("()") -> element.withInsertHandler(ParenthesesInsertHandler.NO_PARAMETERS)
                else -> element.withInsertHandler(ParenthesesInsertHandler.WITH_PARAMETERS)
            }
        }
    }

    private companion object {
        private val REGEX = JanitorTokenTypes.get(JanitorLexer.REGEX_LITERAL)
    }
}
