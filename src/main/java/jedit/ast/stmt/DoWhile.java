package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** do 文（{@code do { } while (...);}）。 */
public final class DoWhile extends Statement {
    DoWhile(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 繰り返す文。 */
    public Statement body() {
        return part(statementContext().statement(0), Statement.class);
    }

    /** 条件の式。 */
    public Expression condition() {
        return part(statementContext().expression(0), Expression.class);
    }
}
