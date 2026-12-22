package jedit.ast.stmt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Annotation;
import jedit.ast.Type;
import jedit.ast.Variable;
import jedit.parser.JavaParser;

/** ローカル変数の宣言（{@code final int a = 1, b;}、{@code var v = 2;}）。指すノードは末尾の ; を含む blockStatement。 */
public final class LocalVariable extends Statement {
    LocalVariable(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 宣言の型。{@code var} なら null。 */
    public Type type() {
        return part(declaration().typeType(), Type.class);
    }

    /** 宣言される変数を順に。{@code var} の形では、宣言全体を指す Variable が 1 つ。 */
    public List<Variable> variables() {
        JavaParser.LocalVariableDeclarationContext d = declaration();
        if (d.variableDeclarators() == null) {
            return parts(Collections.singletonList(d), Variable.class);
        }
        return parts(d.variableDeclarators().variableDeclarator(), Variable.class);
    }

    /** final が付いているか。 */
    public boolean isFinal() {
        for (JavaParser.VariableModifierContext m : declaration().variableModifier()) {
            if (m.FINAL() != null) {
                return true;
            }
        }
        return false;
    }

    /** 型の前に書かれたアノテーション。 */
    public List<Annotation> annotations() {
        List<JavaParser.AnnotationContext> annotations = new ArrayList<>();
        for (JavaParser.VariableModifierContext m : declaration().variableModifier()) {
            if (m.annotation() != null) {
                annotations.add(m.annotation());
            }
        }
        return parts(annotations, Annotation.class);
    }

    private JavaParser.LocalVariableDeclarationContext declaration() {
        return ((JavaParser.BlockStatementContext) context).localVariableDeclaration();
    }
}
