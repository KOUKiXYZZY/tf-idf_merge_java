package jedit;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/**
 * コンストラクタの宣言（record の短い形 {@code public P { }} を含む）。
 * 指すノードは classBodyDeclaration か、短い形では compactConstructorDeclaration。
 */
public final class ConstructorDecl extends Decl {
    ConstructorDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** コンストラクタの名前（クラスの名前）。 */
    public String name() {
        return declarationNode().getRuleContext(JavaParser.IdentifierContext.class, 0).getText();
    }

    /** 型引数の宣言（{@code <T> A(T t)} の T）を順に。なければ空。 */
    public List<TypeParameter> typeParameters() {
        return AstDeclarations.typeParameters(this,
                declarationNode().getParent().getRuleContext(JavaParser.TypeParametersContext.class, 0));
    }

    /** 仮引数を順に。レシーバの宣言は入らない。短い形では空。 */
    public List<Parameter> parameters() {
        return AstDeclarations.parameters(this,
                declarationNode().getRuleContext(JavaParser.FormalParametersContext.class, 0));
    }

    /** throws の後ろの型を順に。なければ空。 */
    public List<Type> thrown() {
        return AstDeclarations.thrown(this, declarationNode().getRuleContext(JavaParser.QualifiedNameListContext.class, 0));
    }

    /** 本体。 */
    public Block body() {
        return part(declarationNode().getRuleContext(JavaParser.BlockContext.class, 0), Block.class);
    }

    /** record の短い形（{@code public P { }}）か。 */
    public boolean isCompact() {
        return context instanceof JavaParser.CompactConstructorDeclarationContext;
    }

    /** このコンストラクタの MethodEdit（constructors() が返すものと同じ）。短い形では null。 */
    public MethodEdit edit() {
        return source.methodAt(declarationNode());
    }
}
