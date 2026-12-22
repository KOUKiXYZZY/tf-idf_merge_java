package jedit.ast;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** package の宣言（{@code package a.b;}）。 */
public final class PackageDecl extends AstNode {
    PackageDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** パッケージの名前（{@code a.b}）。 */
    public String name() {
        return declaration().qualifiedName().getText();
    }

    /** package の前に書かれたアノテーション（package-info.java のもの）。 */
    public List<Annotation> annotations() {
        return parts(declaration().annotation(), Annotation.class);
    }

    private JavaParser.PackageDeclarationContext declaration() {
        return (JavaParser.PackageDeclarationContext) context;
    }
}
