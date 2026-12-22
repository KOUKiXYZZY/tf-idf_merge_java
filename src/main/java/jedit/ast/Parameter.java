package jedit.ast;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/**
 * 仮引数、record の要素、ラムダ式の引数（型つき、{@code var} つき、名前だけ）。
 * メソッドの {@code A this} の形のレシーバの宣言は、このクラスにならない。
 */
public final class Parameter extends AstNode {
    Parameter(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 引数の名前。 */
    public String name() {
        if (context instanceof JavaParser.FormalParameterContext) {
            return ((JavaParser.FormalParameterContext) context).variableDeclaratorId().identifier().getText();
        }
        if (context instanceof JavaParser.RecordComponentContext) {
            return ((JavaParser.RecordComponentContext) context).identifier().getText();
        }
        if (context instanceof JavaParser.LambdaLVTIParameterContext) {
            return ((JavaParser.LambdaLVTIParameterContext) context).identifier().getText();
        }
        return context.getText(); // ラムダ式の、名前だけの引数
    }

    /** 型。型を書かないラムダ式の引数（名前だけ、{@code var}）なら null。 */
    public Type type() {
        if (context instanceof JavaParser.FormalParameterContext) {
            return part(((JavaParser.FormalParameterContext) context).typeType(), Type.class);
        }
        if (context instanceof JavaParser.RecordComponentContext) {
            return part(((JavaParser.RecordComponentContext) context).typeType(), Type.class);
        }
        return null;
    }

    /** 可変長引数（{@code ...}）か。 */
    public boolean isVarArgs() {
        return context.getToken(JavaParser.ELLIPSIS, 0) != null;
    }

    /** final が付いているか。 */
    public boolean isFinal() {
        for (JavaParser.VariableModifierContext m : modifiers()) {
            if (m.FINAL() != null) {
                return true;
            }
        }
        return false;
    }

    /** 仮引数の前に書かれたアノテーション。 */
    public List<Annotation> annotations() {
        List<JavaParser.AnnotationContext> annotations = new ArrayList<>();
        if (context instanceof JavaParser.RecordComponentContext) {
            // 型の前のものだけ（... の前のものは型のアノテーション）
            for (ParseTree child : context.children) {
                if (child instanceof JavaParser.TypeTypeContext) {
                    break;
                }
                if (child instanceof JavaParser.AnnotationContext) {
                    annotations.add((JavaParser.AnnotationContext) child);
                }
            }
        }
        for (JavaParser.VariableModifierContext m : modifiers()) {
            if (m.annotation() != null) {
                annotations.add(m.annotation());
            }
        }
        return parts(annotations, Annotation.class);
    }

    /** 型の前の修飾子（final とアノテーション）。 */
    private List<JavaParser.VariableModifierContext> modifiers() {
        if (context instanceof JavaParser.FormalParameterContext) {
            return ((JavaParser.FormalParameterContext) context).variableModifier();
        }
        if (context instanceof JavaParser.LambdaLVTIParameterContext) {
            return ((JavaParser.LambdaLVTIParameterContext) context).variableModifier();
        }
        return new ArrayList<>();
    }
}
