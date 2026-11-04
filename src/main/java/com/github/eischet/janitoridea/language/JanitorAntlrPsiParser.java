package com.github.eischet.janitoridea.language;

import com.eischet.janitor.lang.JanitorBaseVisitor;
import com.eischet.janitor.lang.JanitorLexer;
import com.eischet.janitor.lang.JanitorParser;
import com.github.eischet.janitoridea.language.psi.JanitorElementTypes;
import com.intellij.lang.ASTNode;
import com.intellij.lang.PsiBuilder;
import com.intellij.lang.PsiParser;
import com.intellij.psi.tree.IElementType;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Token;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class JanitorAntlrPsiParser implements PsiParser {
    @Override
    public ASTNode parse(IElementType root, PsiBuilder builder) {
        PsiBuilder.Marker rootMarker = builder.mark();
        CharSequence text = builder.getOriginalText();

        // only finds the declarations; JanitorDiagnosticsAnnotator marks the errors, with the messages of Janitor's compiler
        JanitorLexer lexer = new JanitorLexer(CharStreams.fromString(text.toString()));
        lexer.removeErrorListeners();
        CommonTokenStream tokenStream = new CommonTokenStream(lexer);
        JanitorParser parser = new JanitorParser(tokenStream);
        parser.removeErrorListeners();
        JanitorParser.ScriptContext script = parser.script();

        Map<Integer, IElementType> declarations = new HashMap<>();
        new DeclarationCollector(declarations).visit(script);

        while (!builder.eof()) {
            int tokenStart = builder.getCurrentOffset();
            IElementType elementType = declarations.get(tokenStart);
            if (elementType != null) {
                PsiBuilder.Marker marker = builder.mark();
                builder.advanceLexer();
                marker.done(elementType);
            } else {
                builder.advanceLexer();
            }
        }

        rootMarker.done(root);
        return builder.getTreeBuilt();
    }

    private static final class DeclarationCollector extends JanitorBaseVisitor<Void> {
        private final Map<Integer, IElementType> declarations;

        private DeclarationCollector(Map<Integer, IElementType> declarations) {
            this.declarations = declarations;
        }

        @Override
        public Void visitFunctionDeclaration(JanitorParser.FunctionDeclarationContext ctx) {
            mark(ctx.validIdentifier(), JanitorElementTypes.FUNCTION_DECLARATION);
            return super.visitFunctionDeclaration(ctx);
        }

        @Override
        public Void visitImportPlain(JanitorParser.ImportPlainContext ctx) {
            // "import foo;" declares foo, "import foo as bar;" only bar
            if (ctx.importAlias() == null) {
                mark(ctx.validIdentifier(), JanitorElementTypes.IMPORT_ALIAS);
            }
            return super.visitImportPlain(ctx);
        }

        @Override
        public Void visitImportAlias(JanitorParser.ImportAliasContext ctx) {
            mark(ctx.validIdentifier(), JanitorElementTypes.IMPORT_ALIAS);
            return super.visitImportAlias(ctx);
        }

        @Override
        public Void visitForStatement(JanitorParser.ForStatementContext ctx) {
            mark(ctx.validIdentifier(), JanitorElementTypes.LOOP_VARIABLE);
            return super.visitForStatement(ctx);
        }

        @Override
        public Void visitForRangeStatement(JanitorParser.ForRangeStatementContext ctx) {
            mark(ctx.validIdentifier(), JanitorElementTypes.LOOP_VARIABLE);
            return super.visitForRangeStatement(ctx);
        }

        @Override
        public Void visitCatchClause(JanitorParser.CatchClauseContext ctx) {
            mark(ctx.validIdentifier(), JanitorElementTypes.CATCH_PARAMETER);
            return super.visitCatchClause(ctx);
        }

        @Override
        public Void visitFormalParameter(JanitorParser.FormalParameterContext ctx) {
            mark(ctx.validIdentifier(), isLambdaParameter(ctx) ? JanitorElementTypes.LAMBDA_PARAMETER : JanitorElementTypes.FORMAL_PARAMETER);
            return super.visitFormalParameter(ctx);
        }

        @Override
        public Void visitFormalParameterWithDefault(JanitorParser.FormalParameterWithDefaultContext ctx) {
            mark(ctx.validIdentifier(), isLambdaParameter(ctx) ? JanitorElementTypes.LAMBDA_PARAMETER : JanitorElementTypes.FORMAL_PARAMETER);
            return super.visitFormalParameterWithDefault(ctx);
        }

        @Override
        public Void visitVarArgList(JanitorParser.VarArgListContext ctx) {
            mark(ctx.validIdentifier(), isLambdaParameter(ctx) ? JanitorElementTypes.LAMBDA_PARAMETER : JanitorElementTypes.FORMAL_PARAMETER);
            return super.visitVarArgList(ctx);
        }

        @Override
        public Void visitKwArgList(JanitorParser.KwArgListContext ctx) {
            mark(ctx.validIdentifier(), isLambdaParameter(ctx) ? JanitorElementTypes.LAMBDA_PARAMETER : JanitorElementTypes.FORMAL_PARAMETER);
            return super.visitKwArgList(ctx);
        }

        @Override
        public Void visitLambdaParameters(JanitorParser.LambdaParametersContext ctx) {
            List<JanitorParser.ValidIdentifierContext> identifiers = ctx.validIdentifier();
            if (identifiers != null && !identifiers.isEmpty()) {
                for (JanitorParser.ValidIdentifierContext identifier : identifiers) {
                    mark(identifier, JanitorElementTypes.LAMBDA_PARAMETER);
                }
            }
            return super.visitLambdaParameters(ctx);
        }

        @Override
        public Void visitAssignmentStatement(JanitorParser.AssignmentStatementContext ctx) {
            JanitorParser.ExpressionContext left = ctx.expression(0);
            if (left instanceof JanitorParser.IdentifierContext identifier) {
                mark(identifier.validIdentifier(), JanitorElementTypes.ASSIGNMENT_TARGET);
            }
            return super.visitAssignmentStatement(ctx);
        }

        private void mark(JanitorParser.ValidIdentifierContext ctx, IElementType type) {
            if (ctx == null) {
                return;
            }
            Token token = ctx.getStart();
            if (token != null && token.getStartIndex() >= 0) {
                declarations.put(token.getStartIndex(), type);
            }
        }

        @SuppressWarnings("BooleanMethodIsAlwaysInverted")
        private boolean isLambdaParameter(org.antlr.v4.runtime.ParserRuleContext ctx) {
            org.antlr.v4.runtime.ParserRuleContext current = ctx;
            while (current != null) {
                if (current instanceof JanitorParser.LambdaParametersContext) {
                    return true;
                }
                current = current.getParent();
            }
            return false;
        }
    }
}
