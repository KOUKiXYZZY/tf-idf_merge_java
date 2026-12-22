package jedit.ast.decl;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** class の宣言。 */
public final class ClassDecl extends TypeDecl {
    ClassDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** extends の後ろの型。なければ null。 */
    public Type superclass() {
        return part(classDeclaration().typeType(), Type.class);
    }

    /** implements の後ろの型を順に。なければ空。 */
    public List<Type> interfaces() {
        return AstDeclarations.typesAfter(this, classDeclaration(), JavaParser.IMPLEMENTS);
    }

    /** permits の後ろの型を順に。なければ空。 */
    public List<Type> permits() {
        return AstDeclarations.typesAfter(this, classDeclaration(), JavaParser.PERMITS);
    }

    @Override
    ParserRuleContext body() {
        return classDeclaration().classBody();
    }

    private JavaParser.ClassDeclarationContext classDeclaration() {
        return (JavaParser.ClassDeclarationContext) declarationNode();
    }
}
