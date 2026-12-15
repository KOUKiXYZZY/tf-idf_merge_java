package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/**
 * メソッド呼び出し（{@code foo(1)}、{@code obj.foo(1)}、{@code obj.<T>foo(1)}、{@code super.foo()}、{@code A.super.foo()}）。
 * 指すノードはレシーバを含む呼び出しの全体なので、replace はレシーバごと置き換える。
 */
public final class MethodCall extends Expression {
    MethodCall(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** メソッドの名前。 */
    public String name() {
        return AstExpressions.name(AstExpressions.invocation(context)).getText();
    }

    /** . の前の式（{@code obj.foo()} の {@code obj}）。. のない呼び出しなら null。{@code A.super.foo()} なら {@code A}。 */
    public Expression receiver() {
        return part(AstExpressions.scope(context), Expression.class);
    }

    /** 実引数を順に。 */
    public List<Expression> arguments() {
        return arguments(this, context);
    }

    /** {@code A.super.foo()} の形か。そのとき receiver() は {@code A}。 */
    public boolean isQualifiedSuper() {
        return AstExpressions.isQualifiedSuper(context);
    }

    /** 呼び出しの式 context の実引数（MethodCall と ConstructorCall で共有する）。 */
    static List<Expression> arguments(AstNode node, ParserRuleContext context) {
        JavaParser.ArgumentsContext arguments = AstExpressions.arguments(AstExpressions.invocation(context));
        if (arguments.expressionList() == null) {
            return new ArrayList<>();
        }
        return node.parts(arguments.expressionList().expression(), Expression.class);
    }
}
