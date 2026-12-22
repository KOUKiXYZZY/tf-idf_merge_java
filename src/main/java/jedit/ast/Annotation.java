package jedit.ast;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** アノテーション（{@code @A}、{@code @A(1)}、{@code @A(x = 1)}）。 */
public final class Annotation extends AstNode {
    Annotation(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /**
     * このアノテーションを消す（Node.remove と同じ決まり。行にほかに何もなければ行ごと、同じ行に続くものがあれば間の空白も）。
     * ほかのアノテーションの要素の値（{@code @A(@B)}、{@code @A({@B, @C})}、{@code @A(x = @B)} の {@code @B}）は
     * UnsupportedOperationException（値がなくなる、または区切りの , が残る）。
     */
    @Override
    public void remove() {
        if (context.getParent() instanceof JavaParser.AnnotationValueContext) {
            throw unsupported("remove", "as an element value of another annotation");
        }
        node().remove();
    }

    /** アノテーションの名前（{@code @a.B(1)} なら {@code a.B}）。 */
    public String name() {
        return ((JavaParser.AnnotationContext) context).qualifiedName().getText();
    }

    /** 書かれた要素の名前を順に。名前なしの値は含まない。 */
    public List<String> names() {
        List<String> result = new ArrayList<>();
        for (JavaParser.AnnotationFieldValueContext v : values()) {
            if (v.identifier() != null) {
                result.add(v.identifier().getText());
            }
        }
        return result;
    }

    /** value 要素の値（value("value") と同じ）。{@code @A(1)} の {@code 1} も {@code @A(value = 1)} の {@code 1} も返す。 */
    public AstNode value() {
        return value("value");
    }

    /** 要素 name の値（式、アノテーション、ArrayInitializer のどれか）。書かれていなければ null。名前なしの値は value の値。 */
    public AstNode value(String name) {
        for (JavaParser.AnnotationFieldValueContext v : values()) {
            String n = v.identifier() != null ? v.identifier().getText() : "value";
            if (n.equals(name)) {
                return valueOf(this, v.annotationValue());
            }
        }
        return null;
    }

    /** かっこの中の要素を順に。かっこがなければ空。 */
    private List<JavaParser.AnnotationFieldValueContext> values() {
        JavaParser.AnnotationFieldValuesContext values = ((JavaParser.AnnotationContext) context).annotationFieldValues();
        return values == null ? new ArrayList<>() : values.annotationFieldValue();
    }

    /** 内部用。annotationValue の値。{ で始まるならそれ自身（ArrayInitializer）、違えば中の式かアノテーション。 */
    public static AstNode valueOf(AstNode node, JavaParser.AnnotationValueContext value) {
        if (value.LBRACE() != null) {
            return node.part(value, AstNode.class);
        }
        return node.part((ParserRuleContext) value.getChild(0), AstNode.class);
    }
}
