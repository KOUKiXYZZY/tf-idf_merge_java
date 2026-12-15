package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/** return 文（{@code return x;}）。 */
public final class Return extends Statement {
    Return(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** return の後ろの式。{@code return;} なら null。 */
    public Expression value() {
        return part(statementContext().expression(0), Expression.class);
    }
}
