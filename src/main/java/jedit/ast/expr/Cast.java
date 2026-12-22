package jedit.ast.expr;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** キャスト（{@code (T) a}、{@code (A & B) a}）。 */
public final class Cast extends Expression {
    Cast(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** かっこの中の最初の型。 */
    public Type type() {
        return part(cast().typeType(0), Type.class);
    }

    /** かっこの中の型を順に（{@code (A & B) a} なら A、B）。 */
    public List<Type> types() {
        return parts(cast().typeType(), Type.class);
    }

    /** キャストする式。 */
    public Expression expression() {
        return part(cast().expression(), Expression.class);
    }

    private JavaParser.CastExpressionContext cast() {
        return (JavaParser.CastExpressionContext) context;
    }
}
