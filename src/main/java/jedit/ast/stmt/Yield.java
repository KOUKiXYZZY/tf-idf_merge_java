package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** yield 文（{@code yield x;}）。 */
public final class Yield extends Statement {
    Yield(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** yield の後ろの式。 */
    public Expression value() {
        return part(statementContext().expression(0), Expression.class);
    }
}
