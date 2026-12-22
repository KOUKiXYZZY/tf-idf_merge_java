package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;

/** synchronized 文（{@code synchronized (x) { }}）。 */
public final class Synchronized extends Statement {
    Synchronized(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** かっこの中の、ロックに使う式。 */
    public Expression lock() {
        return part(statementContext().expression(0), Expression.class);
    }

    /** 本体。 */
    public Block body() {
        return part(statementContext().block(), Block.class);
    }
}
