package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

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
