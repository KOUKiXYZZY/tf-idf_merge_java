package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** クラスリテラル（{@code String.class}、{@code int.class}、{@code void.class}）。 */
public final class ClassLiteral extends Expression {
    ClassLiteral(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** .class の前の型。 */
    public Type type() {
        return part(((JavaParser.PrimaryExpressionContext) context).primary().typeTypeOrVoid(), Type.class);
    }
}
