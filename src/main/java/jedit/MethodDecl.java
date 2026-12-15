package jedit;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/**
 * メソッドの宣言（インターフェースのものを含む）。指すノードは classBodyDeclaration か interfaceBodyDeclaration。
 * 宣言そのもののノードは methodDeclaration か interfaceCommonBodyDeclaration で、型引数の宣言はその外側に書かれる。
 */
public final class MethodDecl extends Decl {
    MethodDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** メソッドの名前。 */
    public String name() {
        return declarationNode().getRuleContext(JavaParser.IdentifierContext.class, 0).getText();
    }

    /** 戻り値の型（{@code void} も Type）。 */
    public Type returnType() {
        return part(declarationNode().getRuleContext(JavaParser.TypeTypeOrVoidContext.class, 0), Type.class);
    }

    /** 型引数の宣言（{@code <T> void f()} の T）を順に。なければ空。 */
    public List<TypeParameter> typeParameters() {
        return AstDeclarations.typeParameters(this,
                declarationNode().getParent().getRuleContext(JavaParser.TypeParametersContext.class, 0));
    }

    /** 仮引数を順に。レシーバの宣言（{@code A this}）は入らない。 */
    public List<Parameter> parameters() {
        return AstDeclarations.parameters(this,
                declarationNode().getRuleContext(JavaParser.FormalParametersContext.class, 0));
    }

    /** throws の後ろの型を順に。なければ空。 */
    public List<Type> thrown() {
        return AstDeclarations.thrown(this, declarationNode().getRuleContext(JavaParser.QualifiedNameListContext.class, 0));
    }

    /** 本体。なければ（{@code abstract void f();} など）null。 */
    public Block body() {
        JavaParser.MethodBodyContext body = declarationNode().getRuleContext(JavaParser.MethodBodyContext.class, 0);
        return part(body.block(), Block.class);
    }

    /** このメソッドの MethodEdit（methods() が返すものと同じ）。 */
    public MethodEdit edit() {
        return source.methodAt(declarationNode());
    }
}
