package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/**
 * instanceof（{@code a instanceof T}、{@code a instanceof T t}、{@code a instanceof Point(int x, int y)}）。
 * 変数のない形なら type()、変数や分解のある形なら pattern() が返り、もう一方は null。
 */
public final class InstanceOf extends Expression {
    InstanceOf(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 調べる式。 */
    public Expression expression() {
        return part(instanceOf().expression(), Expression.class);
    }

    /** 変数のない形の型。パターンの形なら null。 */
    public Type type() {
        return part(instanceOf().typeType(), Type.class);
    }

    /** 変数や分解のある形のパターン。変数のない形なら null。 */
    public MatchPattern pattern() {
        JavaParser.InstanceOfOperatorExpressionContext i = instanceOf();
        return part(i.pattern() != null ? i.pattern() : i.typeType(), MatchPattern.class);
    }

    private JavaParser.InstanceOfOperatorExpressionContext instanceOf() {
        return (JavaParser.InstanceOfOperatorExpressionContext) context;
    }
}
