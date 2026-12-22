package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** if 文。{@code else if} の後ろは、elseBranch() が返す別の If になる。 */
public final class If extends Statement {
    If(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 条件の式。 */
    public Expression condition() {
        return part(statementContext().expression(0), Expression.class);
    }

    /** 条件が成り立つときの文。 */
    public Statement thenBranch() {
        return part(statementContext().statement(0), Statement.class);
    }

    /** else の後ろの文。else がなければ null。 */
    public Statement elseBranch() {
        return part(statementContext().statement(1), Statement.class);
    }
}
