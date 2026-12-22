package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.Type;
import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/** {@code try (...)} の中の資源 1 つ（{@code R r = open()}、{@code var r = open()}、すでにある変数の名前だけ）。 */
public final class Resource extends AstNode {
    Resource(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 変数の名前。名前だけの形では、その名前（{@code a.b} のような形なら、その全体）。 */
    public String name() {
        JavaParser.ResourceContext r = resource();
        if (r.variableDeclaratorId() != null) {
            return r.variableDeclaratorId().identifier().getText();
        }
        if (r.identifier() != null) {
            return r.identifier().getText();
        }
        return r.qualifiedName().getText();
    }

    /** 宣言の型。{@code var} の形と名前だけの形では null。 */
    public Type type() {
        return part(resource().classOrInterfaceType(), Type.class);
    }

    /** = の後ろの式。名前だけの形では null。 */
    public Expression initializer() {
        return part(resource().expression(), Expression.class);
    }

    private JavaParser.ResourceContext resource() {
        return (JavaParser.ResourceContext) context;
    }
}
