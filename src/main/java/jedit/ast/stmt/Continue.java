package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** continue 文（{@code continue;}、{@code continue label;}）。 */
public final class Continue extends Statement {
    Continue(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** continue の後ろのラベル。なければ null。 */
    public String label() {
        JavaParser.IdentifierContext label = statementContext().identifier();
        return label == null ? null : label.getText();
    }
}
