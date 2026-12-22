package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;

/** ラベルの付いた文（{@code label: 文}）。 */
public final class Labeled extends Statement {
    Labeled(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** ラベルの名前。 */
    public String label() {
        return statementContext().identifierLabel.getText();
    }

    /** ラベルの付いた文。 */
    public Statement statement() {
        return part(statementContext().statement(0), Statement.class);
    }
}
