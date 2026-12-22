package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 単項演算（{@code -a}、{@code !a}、{@code ++i}、{@code i++}）。 */
public final class Unary extends Expression {
    Unary(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 演算子（{@code -}、{@code !}、{@code ++} など）。 */
    public String operator() {
        if (isPostfix()) {
            return ((JavaParser.PostIncrementDecrementOperatorExpressionContext) context).postfix.getText();
        }
        return ((JavaParser.UnaryOperatorExpressionContext) context).prefix.getText();
    }

    /** 演算の対象の式。 */
    public Expression operand() {
        return part(context.getRuleContext(JavaParser.ExpressionContext.class, 0), Expression.class);
    }

    /** 後置（{@code i++}、{@code i--}）か。 */
    public boolean isPostfix() {
        return context instanceof JavaParser.PostIncrementDecrementOperatorExpressionContext;
    }
}
