package jedit.ast.decl;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.ast.Parameter;
import jedit.ast.Type;
import jedit.ast.TypeParameter;
import jedit.ast.stmt.Block;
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

    /** 末尾に仮引数を足す（MethodEdit.addParameter）。短い形では UnsupportedOperationException。 */
    public ConstructorDecl addParameter(String code) {
        requireEdit("addParameter").addParameter(code);
        return this;
    }

    /** 書き換え前の index 番目の前に仮引数を足す（MethodEdit.addParameter）。短い形では UnsupportedOperationException。 */
    public ConstructorDecl addParameter(int index, String code) {
        requireEdit("addParameter").addParameter(index, code);
        return this;
    }

    /** 書き換え前の index 番目の仮引数を消す（MethodEdit.removeParameter）。短い形では UnsupportedOperationException。 */
    public ConstructorDecl removeParameter(int index) {
        requireEdit("removeParameter").removeParameter(index);
        return this;
    }

    /**
     * 本体の先頭に文を入れる（MethodEdit.insertAtStart）。短い形では UnsupportedOperationException
     * （本体へは body().insertAtStart で入れられる）。
     */
    public ConstructorDecl insertAtStart(String statement) {
        requireEdit("insertAtStart").insertAtStart(statement);
        return this;
    }

    /**
     * 本体の末尾に文を入れる（MethodEdit.insertAtEnd）。短い形では UnsupportedOperationException
     * （本体へは body().insertAtEnd で入れられる）。
     */
    public ConstructorDecl insertAtEnd(String statement) {
        requireEdit("insertAtEnd").insertAtEnd(statement);
        return this;
    }

    /** 本体（{ から } まで）を置き換える（MethodEdit.replaceBody）。短い形では UnsupportedOperationException。 */
    public ConstructorDecl replaceBody(String block) {
        requireEdit("replaceBody").replaceBody(block);
        return this;
    }

    /** edit()。短い形（MethodEdit がない）なら UnsupportedOperationException。 */
    private MethodEdit requireEdit(String operation) {
        MethodEdit edit = edit();
        if (edit == null) {
            throw unsupported(operation, "in the compact form (no MethodEdit)");
        }
        return edit;
    }
}
