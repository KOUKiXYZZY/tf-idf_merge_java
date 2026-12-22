package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 代入（{@code a = b}、{@code a += b} など）。 */
public final class Assignment extends Expression {
    Assignment(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 代入先の式。 */
    public Expression target() {
        return part(((JavaParser.BinaryOperatorExpressionContext) context).expression(0), Expression.class);
    }

    /** 演算子（{@code =}、{@code +=}、{@code >>>=} など）。 */
    public String operator() {
        return Binary.operator(context);
    }

    /** 代入する値の式。 */
    public Expression value() {
        return part(((JavaParser.BinaryOperatorExpressionContext) context).expression(1), Expression.class);
    }
}
