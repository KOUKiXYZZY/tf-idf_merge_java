package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/** ; だけの文。 */
public final class Empty extends Statement {
    Empty(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }
}
