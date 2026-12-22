package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 配列の要素の参照（{@code a[i]}）。 */
public final class ArrayAccess extends Expression {
    ArrayAccess(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 配列の式（{@code a[i][j]} なら {@code a[i]}）。 */
    public Expression array() {
        return part(((JavaParser.SquareBracketExpressionContext) context).expression(0), Expression.class);
    }

    /** 添字の式。 */
    public Expression index() {
        return part(((JavaParser.SquareBracketExpressionContext) context).expression(1), Expression.class);
    }
}
