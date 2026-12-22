package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;

/** {@code this} と {@code Outer.this}。 */
public final class This extends Expression {
    This(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** {@code Outer.this} の {@code Outer}。ただの {@code this} なら null。 */
    public Expression qualifier() {
        return part(AstExpressions.scope(context), Expression.class);
    }
}
