package com.github.eischet.janitoridea

import com.eischet.janitor.api.JanitorScriptProcess
import com.eischet.janitor.api.types.JanitorObject
import com.eischet.janitor.api.types.builtin.JNull
import com.eischet.janitor.api.types.functions.JCallArgs
import com.eischet.janitor.lang.JanitorLexer
import com.eischet.janitor.runtime.BaseRuntime
import com.github.eischet.janitoridea.highlighting.JanitorSyntaxHighlighter
import com.github.eischet.janitoridea.janitor.IdeScriptingEnvironment
import com.github.eischet.janitoridea.language.JanitorFileType
import com.github.eischet.janitoridea.language.doc.JanitorDocumentationProvider
import com.github.eischet.janitoridea.language.psi.JanitorImportAlias
import com.github.eischet.janitoridea.lexer.JanitorLexerAdapter
import com.github.eischet.janitoridea.lexer.JanitorTokenTypes
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class JanitorEditorSupportTest : BasePlatformTestCase() {

    private fun errorsOf(text: String): List<String> {
        myFixture.configureByText(JanitorFileType.INSTANCE, text)
        return myFixture.doHighlighting(HighlightSeverity.ERROR).map { it.description }
    }

    fun testCurrentLanguageHasNoErrors() {
        val script = """
            #!/usr/bin/env janitor
            import files;
            ok = 17 in [16, 17, 18] and 1 not in [2, 3];
            big = 0xFFFF + 1_000;
            when = @2026-1-5;
            if (ok) { print(big, when) }
        """.trimIndent()
        assertEmpty(errorsOf(script))
    }

    fun testSyntaxErrorsUseJanitorsMessages() {
        val errors = errorsOf("foo(1, 2 bar);\n")
        assertSize(1, errors)
        assertTrue(errors.single(), errors.single().contains("unexpected 'bar'"))
    }

    fun testCompilerErrorsAreMarkedAtTheirPlace() {
        myFixture.configureByText(JanitorFileType.INSTANCE, "a = 1;\nb = 017;\n")
        val error = myFixture.doHighlighting(HighlightSeverity.ERROR).single()
        // Janitor's location ends at the start of the last token, so a single token is marked by its first character
        assertEquals("a = 1;\nb = ".length, error.startOffset)
    }

    fun testModulesOfTheStandaloneReplCanBeImported() {
        val env = IdeScriptingEnvironment(project) { }
        val runtime = object : BaseRuntime(env) {
            override fun print(process: JanitorScriptProcess, args: JCallArgs): JanitorObject = JNull.NULL
        }
        for (module in listOf("files", "os", "httpclient", "collections", "commonmark", "mcp", "pdf", "msgraph", "mustang", "docusign")) {
            runtime.compile("test", "import $module;").run()
        }
    }

    fun testShebangIsAComment() {
        val lexer = JanitorLexerAdapter()
        lexer.start("#!/usr/bin/env janitor\nx = 1;\n")
        assertEquals(JanitorTokenTypes.get(JanitorLexer.SHEBANG), lexer.tokenType)
        val keys = JanitorSyntaxHighlighter().getTokenHighlights(lexer.tokenType)
        assertEquals(DefaultLanguageHighlighterColors.LINE_COMMENT, keys.single().fallbackAttributeKey)
    }

    fun testCompletionOfStringMembers() {
        myFixture.configureByText(JanitorFileType.INSTANCE, "x = \"abc\".startsW<caret>")
        myFixture.completeBasic()
        assertContainsElements(myFixture.lookupElementStrings!!, "startsWithIgnoreCase")
    }

    fun testCompletionOfIdeGlobal() {
        myFixture.configureByText(JanitorFileType.INSTANCE, "ide.currentF<caret>")
        myFixture.completeBasic()
        // the only match is inserted right away
        assertTrue(myFixture.editor.document.text, myFixture.editor.document.text.startsWith("ide.currentFile()"))
    }

    fun testCompletionKnowsKeywordsAndOwnNames() {
        myFixture.configureByText(JanitorFileType.INSTANCE, "counter = 1;\nco<caret>")
        myFixture.completeBasic()
        assertContainsElements(myFixture.lookupElementStrings!!, "counter", "continue")
    }

    fun testNoCompletionInComments() {
        myFixture.configureByText(JanitorFileType.INSTANCE, "// co<caret>\n")
        myFixture.completeBasic()
        assertEmpty(myFixture.lookupElementStrings.orEmpty())
    }

    fun testPlainImportDeclaresTheModuleName() {
        val file = myFixture.configureByText(JanitorFileType.INSTANCE, "import files;\nimport os as system;\n")
        val names = PsiTreeUtil.collectElementsOfType(file, JanitorImportAlias::class.java).map { it.name }
        assertSameElements(names, "files", "system")
    }

    fun testDocumentationOfBuiltinMember() {
        myFixture.configureByText(JanitorFileType.INSTANCE, "x = \"abc\".start<caret>sWithIgnoreCase(\"A\");\n")
        val element = myFixture.file.findElementAt(myFixture.caretOffset)!!
        val doc = JanitorDocumentationProvider().generateDoc(element, element)
        assertNotNull(doc)
        assertTrue(doc!!, doc.contains("startsWithIgnoreCase("))
    }
}
