package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** break 文（{@code break;}、{@code break label;}）。 */
public final class Break extends Statement {
    Break(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** break の後ろのラベル。なければ null。 */
    public String label() {
        JavaParser.IdentifierContext label = statementContext().identifier();
        return label == null ? null : label.getText();
    }
}
