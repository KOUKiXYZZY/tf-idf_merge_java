package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** かっこで囲んだ式（{@code (a)}）。 */
public final class Parenthesized extends Expression {
    Parenthesized(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** かっこの中の式。 */
    public Expression inner() {
        return part(((JavaParser.PrimaryExpressionContext) context).primary().expression(), Expression.class);
    }
}
