package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 二項演算（{@code a + b}、{@code a && b}、{@code a << b}）。代入は Assignment。 */
public final class Binary extends Expression {
    Binary(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 左の式。 */
    public Expression left() {
        return part(((JavaParser.BinaryOperatorExpressionContext) context).expression(0), Expression.class);
    }

    /** 演算子。{@code <<}、{@code >>}、{@code >>>} は、文法では {@code <} や {@code >} が並ぶだけなので、つないで 1 つにする。 */
    public String operator() {
        return operator(context);
    }

    /** 右の式。 */
    public Expression right() {
        return part(((JavaParser.BinaryOperatorExpressionContext) context).expression(1), Expression.class);
    }

    /** BinaryOperatorExpression の演算子（Binary と Assignment で共有する）。2 つの式の間のトークンをつなぐ。 */
    static String operator(ParserRuleContext context) {
        StringBuilder operator = new StringBuilder();
        for (ParseTree child : context.children) {
            if (child instanceof TerminalNode) {
                operator.append(child.getText());
            }
        }
        return operator.toString();
    }
}
