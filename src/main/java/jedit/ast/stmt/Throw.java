package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** throw 文（{@code throw x;}）。 */
public final class Throw extends Statement {
    Throw(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** throw の後ろの式。 */
    public Expression value() {
        return part(statementContext().expression(0), Expression.class);
    }
}
