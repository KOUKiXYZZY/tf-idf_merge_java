package jedit.ast.decl;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.FieldEdit;
import jedit.JavaSource;
import jedit.ast.Type;
import jedit.ast.Variable;
import jedit.parser.JavaParser;

/**
 * フィールドの宣言（インターフェースと {@code @interface} の定数を含む）。{@code int a, b;} は 1 つ。
 * 宣言そのもののノードは fieldDeclaration、constDeclaration、{@code @interface} の中では annotationTypeElementRest。
 */
public final class FieldDecl extends Decl {
    FieldDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 宣言の型（変数の Variable.type() と同じもの）。 */
    public Type type() {
        return part(declarationNode().getRuleContext(JavaParser.TypeTypeContext.class, 0), Type.class);
    }

    /** 宣言される変数を順に。 */
    public List<Variable> variables() {
        ParserRuleContext d = declarationNode();
        if (d instanceof JavaParser.ConstDeclarationContext) {
            return parts(((JavaParser.ConstDeclarationContext) d).constantDeclarator(), Variable.class);
        }
        JavaParser.VariableDeclaratorsContext declarators = d instanceof JavaParser.FieldDeclarationContext
                ? ((JavaParser.FieldDeclarationContext) d).variableDeclarators()
                : ((JavaParser.AnnotationTypeElementRestContext) d).annotationMethodOrConstantRest()
                        .annotationConstantRest().variableDeclarators();
        return parts(declarators.variableDeclarator(), Variable.class);
    }

    /** 宣言される変数の名前を順に。 */
    public List<String> names() {
        List<String> names = new ArrayList<>();
        for (Variable v : variables()) {
            names.add(v.name());
        }
        return names;
    }

    /** このフィールドの FieldEdit（fields() が返すものと同じ）。{@code @interface} の中の定数では null。 */
    public FieldEdit edit() {
        ParserRuleContext d = declarationNode();
        for (FieldEdit f : source.fields()) {
            if (f.context() == d) {
                return f;
            }
        }
        return null;
    }
}
