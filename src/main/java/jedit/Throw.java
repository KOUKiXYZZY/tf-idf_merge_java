package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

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
