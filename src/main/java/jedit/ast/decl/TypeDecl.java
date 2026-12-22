package jedit.ast.decl;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.TypeParameter;
import jedit.parser.JavaParser;

/**
 * 型の宣言（class、interface、enum、record、{@code @interface}）の親。トップレベル、メンバー、ローカルの型のどれも。
 * 指すノードは修飾子を含む外側のノード（typeDeclaration、localTypeDeclaration、classBodyDeclaration など）。
 */
public abstract class TypeDecl extends Decl {
    TypeDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 型の名前。 */
    public String name() {
        return declarationNode().getRuleContext(JavaParser.IdentifierContext.class, 0).getText();
    }

    /** 型引数の宣言を順に。なければ空。 */
    public List<TypeParameter> typeParameters() {
        return AstDeclarations.typeParameters(this,
                declarationNode().getRuleContext(JavaParser.TypeParametersContext.class, 0));
    }

    /** 本体に書かれた宣言を順に（; だけのものは入らない。enum では定数の後ろの部分。定数は EnumDecl.constants()）。 */
    public List<Decl> members() {
        return AstDeclarations.members(this, body());
    }

    /** members() のうちメソッド。 */
    public List<MethodDecl> methods() {
        return members(MethodDecl.class);
    }

    /** members() のうちコンストラクタ（record の短い形を含む）。 */
    public List<ConstructorDecl> constructors() {
        return members(ConstructorDecl.class);
    }

    /** members() のうちフィールド（インターフェースと {@code @interface} の定数を含む）。 */
    public List<FieldDecl> fields() {
        return members(FieldDecl.class);
    }

    /** members() のうち入れ子の型。 */
    public List<TypeDecl> types() {
        return members(TypeDecl.class);
    }

    private <T extends Decl> List<T> members(Class<T> kind) {
        List<T> result = new ArrayList<>();
        for (Decl d : members()) {
            if (kind.isInstance(d)) {
                result.add(kind.cast(d));
            }
        }
        return result;
    }

    /** 宣言が直下に並ぶ本体のノード（classBody など）。なければ null。 */
    abstract ParserRuleContext body();
}
