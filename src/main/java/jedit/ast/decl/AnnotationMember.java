package jedit.ast.decl;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** {@code @interface} の要素（{@code String value() default "";}）。指すノードは annotationTypeElementDeclaration。 */
public final class AnnotationMember extends Decl {
    AnnotationMember(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    public String name() {
        return methodRest().identifier().getText();
    }

    public Type type() {
        return part(rest().typeType(), Type.class);
    }

    /** default の後ろの値（式、アノテーション、ArrayInitializer のどれか）。なければ null。 */
    public AstNode defaultValue() {
        JavaParser.DefaultValueContext value = methodRest().defaultValue();
        return value == null ? null : part((ParserRuleContext) value.elementValue().getChild(0), AstNode.class);
    }

    private JavaParser.AnnotationTypeElementRestContext rest() {
        return (JavaParser.AnnotationTypeElementRestContext) declarationNode();
    }

    private JavaParser.AnnotationMethodRestContext methodRest() {
        return rest().annotationMethodOrConstantRest().annotationMethodRest();
    }
}
