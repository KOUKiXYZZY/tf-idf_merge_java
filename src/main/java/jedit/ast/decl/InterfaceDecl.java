package jedit.ast.decl;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** interface の宣言（{@code @interface} は AnnotationDecl）。 */
public final class InterfaceDecl extends TypeDecl {
    InterfaceDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** extends の後ろの型を順に。なければ空。 */
    public List<Type> extendsTypes() {
        return AstDeclarations.typesAfter(this, declarationNode(), JavaParser.EXTENDS);
    }

    /** permits の後ろの型を順に。なければ空。 */
    public List<Type> permits() {
        return AstDeclarations.typesAfter(this, declarationNode(), JavaParser.PERMITS);
    }

    @Override
    ParserRuleContext body() {
        return ((JavaParser.InterfaceDeclarationContext) declarationNode()).interfaceBody();
    }
}
