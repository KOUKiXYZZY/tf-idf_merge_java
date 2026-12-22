package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 条件演算（{@code a ? b : c}）。 */
public final class Conditional extends Expression {
    Conditional(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** ? の前の条件。 */
    public Expression condition() {
        return operand(0);
    }

    /** 条件が真のときの式。 */
    public Expression thenExpression() {
        return operand(1);
    }

    /** 条件が偽のときの式。 */
    public Expression elseExpression() {
        return operand(2);
    }

    private Expression operand(int index) {
        return part(((JavaParser.TernaryExpressionContext) context).expression(index), Expression.class);
    }
}
