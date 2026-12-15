package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/** 式だけの文（{@code foo();}、{@code i++;}、{@code x = 1;}）。末尾の ; を含む。 */
public final class ExpressionStatement extends Statement {
    ExpressionStatement(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 文になっている式。 */
    public Expression expression() {
        return part(statementContext().statementExpression, Expression.class);
    }
}
