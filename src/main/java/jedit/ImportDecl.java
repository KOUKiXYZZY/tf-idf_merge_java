package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/** import の宣言（{@code import a.B;}、{@code import static a.B.*;}）。 */
public final class ImportDecl extends AstNode {
    ImportDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** import する名前。{@code .*} は含まない（{@code import static a.B.*;} なら {@code a.B}）。 */
    public String name() {
        return declaration().qualifiedName().getText();
    }

    /** {@code import static} か。 */
    public boolean isStatic() {
        return declaration().STATIC() != null;
    }

    /** {@code .*} の付いた形か。 */
    public boolean isOnDemand() {
        return declaration().MUL() != null;
    }

    private JavaParser.ImportDeclarationContext declaration() {
        return (JavaParser.ImportDeclarationContext) context;
    }
}
