package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/** 式すべての親。指すノードは文法の expression のノード。 */
public abstract class Expression extends AstNode {
    Expression(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** この式がそのまま文になっていれば（{@code foo();} の {@code foo()}）、その ExpressionStatement。違えば null。 */
    public ExpressionStatement statement() {
        ParserRuleContext parent = context.getParent();
        if (parent instanceof JavaParser.StatementContext
                && ((JavaParser.StatementContext) parent).statementExpression == context) {
            return part(parent, ExpressionStatement.class);
        }
        return null;
    }
}
