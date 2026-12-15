package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.parser.JavaParser;

/**
 * 修飾子を持つ宣言（型、メソッド、コンストラクタ、フィールド、初期化子、{@code @interface} の要素）の親。
 * 指すノードは修飾子とアノテーションを含む外側のノード。修飾子は、指すノードから宣言そのもののノードまでの間に
 * 書かれたものをすべて拾う（インターフェースのメソッドでは、2 つの階層に分かれて書かれる）。
 */
public abstract class Decl extends AstNode {
    Decl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 修飾子のキーワード（{@code public}、{@code static}、インターフェースの {@code default} など）を書かれた順に。アノテーションは含まない。 */
    public List<String> modifiers() {
        List<String> result = new ArrayList<>();
        for (ParseTree m : AstDeclarations.modifiers(context)) {
            if (AstDeclarations.annotationOf(m) == null) {
                result.add(m.getText());
            }
        }
        return result;
    }

    /** 修飾子として書かれたアノテーションを、書かれた順に。 */
    public List<Annotation> annotations() {
        List<JavaParser.AnnotationContext> annotations = new ArrayList<>();
        for (ParseTree m : AstDeclarations.modifiers(context)) {
            JavaParser.AnnotationContext a = AstDeclarations.annotationOf(m);
            if (a != null) {
                annotations.add(a);
            }
        }
        return parts(annotations, Annotation.class);
    }

    /** 修飾子のキーワード keyword（{@code "final"} など）が書かれているか。 */
    public boolean hasModifier(String keyword) {
        return modifiers().contains(keyword);
    }

    /** {@code public} が書かれているか。 */
    public boolean isPublic() {
        return hasModifier("public");
    }

    /** {@code protected} が書かれているか。 */
    public boolean isProtected() {
        return hasModifier("protected");
    }

    /** {@code private} が書かれているか。 */
    public boolean isPrivate() {
        return hasModifier("private");
    }

    /** {@code static} が書かれているか（初期化子の {@code static { }} を含む）。 */
    public boolean isStatic() {
        return hasModifier("static");
    }

    /** {@code abstract} が書かれているか。 */
    public boolean isAbstract() {
        return hasModifier("abstract");
    }

    /** {@code final} が書かれているか。 */
    public boolean isFinal() {
        return hasModifier("final");
    }

    /** 宣言そのもののノード（classDeclaration、methodDeclaration など）。 */
    final ParserRuleContext declarationNode() {
        return AstDeclarations.declaration(context);
    }
}
