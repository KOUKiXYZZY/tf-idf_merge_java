package jedit.ast.expr;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.Type;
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

    /** 名前の前に書いた型引数を順に（{@code obj.<T, U>foo()} の T、U）。なければ空。 */
    public List<Type> typeArguments() {
        List<ParserRuleContext> types = new ArrayList<>();
        JavaParser.NonWildcardTypeArgumentsContext explicit = explicitTypeArguments();
        if (explicit != null) {
            types.addAll(explicit.typeList().typeType());
        }
        ParserRuleContext invocation = AstExpressions.invocation(context);
        if (invocation instanceof JavaParser.SuperSuffixContext
                && ((JavaParser.SuperSuffixContext) invocation).typeArguments() != null) {
            types.addAll(((JavaParser.SuperSuffixContext) invocation).typeArguments().typeArgument());
        }
        return parts(types, Type.class);
    }

    /** {@code obj.<T>foo()} と {@code <T>foo()} の型引数。ほかの形なら null。 */
    private JavaParser.NonWildcardTypeArgumentsContext explicitTypeArguments() {
        if (context instanceof JavaParser.MemberReferenceExpressionContext) {
            JavaParser.ExplicitGenericInvocationContext e =
                    ((JavaParser.MemberReferenceExpressionContext) context).explicitGenericInvocation();
            return e == null ? null : e.nonWildcardTypeArguments();
        }
        if (context instanceof JavaParser.PrimaryExpressionContext) {
            return ((JavaParser.PrimaryExpressionContext) context).primary().nonWildcardTypeArguments();
        }
        return null;
    }

    /** {@code A.super.foo()} の形か。そのとき receiver() は {@code A}。 */
    public boolean isQualifiedSuper() {
        return AstExpressions.isQualifiedSuper(context);
    }

    /** この呼び出しの CallEdit（calls() が返すものと同じ）。 */
    public CallEdit edit() {
        return source.callAt(AstExpressions.invocation(context));
    }

    /** メソッドの名前を変える（CallEdit.rename に回す）。 */
    public MethodCall rename(String newName) {
        requireEdit(edit(), "rename").rename(newName);
        return this;
    }

    /** 末尾に実引数を追加する（CallEdit.addArgument に回す）。 */
    public MethodCall addArgument(String code) {
        requireEdit(edit(), "addArgument").addArgument(code);
        return this;
    }

    /** 書き換え前の index 番目の前に実引数を追加する（CallEdit.addArgument に回す）。 */
    public MethodCall addArgument(int index, String code) {
        requireEdit(edit(), "addArgument").addArgument(index, code);
        return this;
    }

    /** 書き換え前の index 番目の実引数を削除する（CallEdit.removeArgument に回す）。 */
    public MethodCall removeArgument(int index) {
        requireEdit(edit(), "removeArgument").removeArgument(index);
        return this;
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
