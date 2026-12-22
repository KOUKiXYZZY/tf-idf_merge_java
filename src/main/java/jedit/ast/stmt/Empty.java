package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;

/** ; だけの文。 */
public final class Empty extends Statement {
    Empty(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }
}
