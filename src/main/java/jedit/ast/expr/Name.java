package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 名前 1 つだけの式（{@code x}）。 */
public final class Name extends Expression {
    Name(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 名前。 */
    public String name() {
        return ((JavaParser.PrimaryExpressionContext) context).primary().identifier().getText();
    }
}
