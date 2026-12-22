package jedit.ast.expr;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.ast.Type;
import jedit.ast.decl.AstDeclarations;
import jedit.ast.decl.Decl;
import jedit.parser.JavaParser;

/**
 * オブジェクトの生成（{@code new C(1)}、{@code new C() { ... }}、{@code outer.new D()}）。配列の生成は ArrayCreation。
 * {@code outer.new D()} は型の記述をまとめたノードがないので、type() は null（typeName() で名前は取れる）。
 */
public final class ObjectCreation extends Expression {
    ObjectCreation(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 作る型の最後の名前（{@code new a.b.C<T>()} なら {@code C}）。 */
    public String typeName() {
        JavaParser.InnerCreatorContext inner = innerCreator();
        if (inner != null) {
            return inner.identifier().getText();
        }
        List<JavaParser.IdentifierContext> names = creator().createdName().identifier();
        return names.get(names.size() - 1).getText();
    }

    /** 作る型（new の後ろの型の記述）。{@code outer.new D()} では null。 */
    public Type type() {
        return innerCreator() != null ? null : part(creator().createdName(), Type.class);
    }

    /** 実引数を順に。 */
    public List<Expression> arguments() {
        JavaParser.ExpressionListContext list = classCreatorRest().arguments().expressionList();
        return list == null ? new ArrayList<>() : parts(list.expression(), Expression.class);
    }

    /** {@code outer.new D()} の {@code outer}。ほかの形なら null。 */
    public Expression outer() {
        return part(AstExpressions.scope(context), Expression.class);
    }

    /** 無名クラスの本体（{@code { ... }}）があるか。 */
    public boolean hasBody() {
        return classCreatorRest().classBody() != null;
    }

    /** 無名クラスの本体に書かれた宣言を順に。本体がなければ空。 */
    public List<Decl> members() {
        return AstDeclarations.members(this, classCreatorRest().classBody());
    }

    /** この生成の CallEdit（creations() が返すものと同じ）。 */
    public CallEdit edit() {
        JavaParser.InnerCreatorContext inner = innerCreator();
        return source.callAt(inner != null ? inner : creator());
    }

    /** 末尾に実引数を追加する（CallEdit.addArgument に回す）。 */
    public ObjectCreation addArgument(String code) {
        requireEdit(edit(), "addArgument").addArgument(code);
        return this;
    }

    /** 書き換え前の index 番目の前に実引数を追加する（CallEdit.addArgument に回す）。 */
    public ObjectCreation addArgument(int index, String code) {
        requireEdit(edit(), "addArgument").addArgument(index, code);
        return this;
    }

    /** 書き換え前の index 番目の実引数を削除する（CallEdit.removeArgument に回す）。 */
    public ObjectCreation removeArgument(int index) {
        requireEdit(edit(), "removeArgument").removeArgument(index);
        return this;
    }

    private JavaParser.CreatorContext creator() {
        return ((JavaParser.ObjectCreationExpressionContext) context).creator();
    }

    /** {@code outer.new D()} の形なら、その {@code D()} の部分。違えば null。 */
    private JavaParser.InnerCreatorContext innerCreator() {
        return context instanceof JavaParser.MemberReferenceExpressionContext
                ? ((JavaParser.MemberReferenceExpressionContext) context).innerCreator() : null;
    }

    private JavaParser.ClassCreatorRestContext classCreatorRest() {
        JavaParser.InnerCreatorContext inner = innerCreator();
        return inner != null ? inner.classCreatorRest() : creator().classCreatorRest();
    }
}
