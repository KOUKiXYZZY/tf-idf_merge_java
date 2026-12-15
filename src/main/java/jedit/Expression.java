package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/** 式すべての親。指すノードは文法の expression のノード。 */
public abstract class Expression extends AstNode {
    Expression(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }
}
