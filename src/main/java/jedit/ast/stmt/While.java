package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** while 文。{@code do ... while} は DoWhile。 */
public final class While extends Statement {
    While(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 条件の式。 */
    public Expression condition() {
        return part(statementContext().expression(0), Expression.class);
    }

    /** 繰り返す文。 */
    public Statement body() {
        return part(statementContext().statement(0), Statement.class);
    }
}
