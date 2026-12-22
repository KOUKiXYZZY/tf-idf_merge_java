package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** リテラル（{@code 1}、{@code "s"}、{@code true}、{@code null} など）。 */
public final class Literal extends Expression {
    /** リテラルの種類。INT は 16 進・8 進・2 進を含み、FLOAT は 16 進の浮動小数点数を含む。 */
    public enum Kind { INT, FLOAT, CHAR, STRING, TEXT_BLOCK, BOOLEAN, NULL }

    Literal(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** リテラルの種類。 */
    public Kind kind() {
        JavaParser.LiteralContext literal = ((JavaParser.PrimaryExpressionContext) context).primary().literal();
        if (literal.integerLiteral() != null) {
            return Kind.INT;
        }
        if (literal.floatLiteral() != null) {
            return Kind.FLOAT;
        }
        if (literal.CHAR_LITERAL() != null) {
            return Kind.CHAR;
        }
        if (literal.STRING_LITERAL() != null) {
            return Kind.STRING;
        }
        if (literal.TEXT_BLOCK() != null) {
            return Kind.TEXT_BLOCK;
        }
        if (literal.BOOL_LITERAL() != null) {
            return Kind.BOOLEAN;
        }
        return Kind.NULL;
    }
}
