package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** assert 文（{@code assert a;}、{@code assert a : b;}）。 */
public final class Assert extends Statement {
    Assert(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 確かめる条件の式。 */
    public Expression condition() {
        return part(statementContext().expression(0), Expression.class);
    }

    /** : の後ろの式。なければ null。 */
    public Expression message() {
        return part(statementContext().expression(1), Expression.class);
    }
}
