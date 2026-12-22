package jedit.ast.expr;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.CallEdit;
import jedit.JavaSource;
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

    /**
     * この呼び出しの CallEdit（calls() が返すものと同じ）。
     * CallEdit のない形（{@code <T>this(...)}、{@code <T>super(...)}）なら null で、
     * そのときの addArgument / removeArgument は UnsupportedOperationException。
     */
    public CallEdit edit() {
        return source.callAt(AstExpressions.invocation(context));
    }

    /** 末尾に実引数を追加する（CallEdit.addArgument に回す）。edit() が null なら UnsupportedOperationException。 */
    public ConstructorCall addArgument(String code) {
        requireEdit(edit(), "addArgument").addArgument(code);
        return this;
    }

    /** 書き換え前の index 番目の前に実引数を追加する（CallEdit.addArgument に回す）。edit() が null なら UnsupportedOperationException。 */
    public ConstructorCall addArgument(int index, String code) {
        requireEdit(edit(), "addArgument").addArgument(index, code);
        return this;
    }

    /** 書き換え前の index 番目の実引数を削除する（CallEdit.removeArgument に回す）。edit() が null なら UnsupportedOperationException。 */
    public ConstructorCall removeArgument(int index) {
        requireEdit(edit(), "removeArgument").removeArgument(index);
        return this;
    }
}
