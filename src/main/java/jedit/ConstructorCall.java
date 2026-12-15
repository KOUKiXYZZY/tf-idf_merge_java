package jedit;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/** コンストラクタの中の、ほかのコンストラクタの呼び出し（{@code this(...)}、{@code super(...)}、{@code outer.super(...)}、{@code <T>this(...)}）。 */
public final class ConstructorCall extends Expression {
    ConstructorCall(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** {@code this(...)} の形か。 */
    public boolean isThis() {
        ParserRuleContext invocation = AstExpressions.invocation(context);
        return !(invocation instanceof JavaParser.SuperSuffixContext) && invocation.getToken(JavaParser.THIS, 0) != null;
    }

    /** {@code super(...)} の形か。 */
    public boolean isSuper() {
        ParserRuleContext invocation = AstExpressions.invocation(context);
        return invocation instanceof JavaParser.SuperSuffixContext || invocation.getToken(JavaParser.SUPER, 0) != null;
    }

    /** 実引数を順に。 */
    public List<Expression> arguments() {
        return MethodCall.arguments(this, context);
    }
}
