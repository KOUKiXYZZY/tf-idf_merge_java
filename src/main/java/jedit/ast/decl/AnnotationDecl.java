package jedit.ast.decl;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** {@code @interface} の宣言。members() には要素（AnnotationMember）、定数（FieldDecl）、入れ子の型が入る。 */
public final class AnnotationDecl extends TypeDecl {
    AnnotationDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    @Override
    ParserRuleContext body() {
        return ((JavaParser.AnnotationTypeDeclarationContext) declarationNode()).annotationTypeBody();
    }
}
