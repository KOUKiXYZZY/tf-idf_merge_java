package jedit.ast;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/**
 * 宣言される変数 1 つ（{@code int a = 1, b;} の {@code a = 1} と {@code b}）。ローカル変数、フィールド、インターフェースの定数のもの。
 * 指すノードは variableDeclarator か constantDeclarator。{@code var x = 1} の形では、宣言全体（localVariableDeclaration）。
 * パターンの中の変数（{@code x instanceof final String s} の s）は、このクラスにならない。
 */
public final class Variable extends AstNode {
    Variable(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 変数の名前。 */
    public String name() {
        if (context instanceof JavaParser.VariableDeclaratorContext) {
            return ((JavaParser.VariableDeclaratorContext) context).variableDeclaratorId().identifier().getText();
        }
        if (context instanceof JavaParser.ConstantDeclaratorContext) {
            return ((JavaParser.ConstantDeclaratorContext) context).identifier().getText();
        }
        return ((JavaParser.LocalVariableDeclarationContext) context).identifier().getText();
    }

    /** 宣言の型。同じ宣言の変数は、同じ Type を返す。{@code var} なら null。 */
    public Type type() {
        if (context instanceof JavaParser.LocalVariableDeclarationContext) {
            return null;
        }
        // variableDeclarator は variableDeclarators の中にあり、型はその外側に書かれている
        ParserRuleContext owner = context.getParent();
        if (context instanceof JavaParser.VariableDeclaratorContext) {
            owner = owner.getParent();
            if (owner instanceof JavaParser.AnnotationConstantRestContext) {
                owner = owner.getParent().getParent(); // @interface の定数: annotationTypeElementRest に型がある
            }
        }
        return part(owner.getRuleContext(JavaParser.TypeTypeContext.class, 0), Type.class);
    }

    /** 名前の後ろの [ の数（{@code int a[][]} なら 2）。型の側の [] は数えない。 */
    public int arrayDimensions() {
        if (context instanceof JavaParser.VariableDeclaratorContext) {
            return AstParts.count(((JavaParser.VariableDeclaratorContext) context).variableDeclaratorId(), JavaParser.LBRACK);
        }
        if (context instanceof JavaParser.ConstantDeclaratorContext) {
            return AstParts.count(context, JavaParser.LBRACK);
        }
        return 0;
    }

    /** = の後ろの初期値（式か ArrayInitializer）。なければ null。 */
    public Expression initializer() {
        JavaParser.VariableInitializerContext initializer = null;
        if (context instanceof JavaParser.VariableDeclaratorContext) {
            initializer = ((JavaParser.VariableDeclaratorContext) context).variableInitializer();
        } else if (context instanceof JavaParser.ConstantDeclaratorContext) {
            initializer = ((JavaParser.ConstantDeclaratorContext) context).variableInitializer();
        } else {
            return part(((JavaParser.LocalVariableDeclarationContext) context).expression(), Expression.class);
        }
        return initializer == null ? null : part((ParserRuleContext) initializer.getChild(0), Expression.class);
    }
}
