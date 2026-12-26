package jedit.ast.expr;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.stmt.SwitchCase;
import jedit.parser.JavaParser;

/** 式として使う switch（{@code x = switch (v) { case 1 -> 2; default -> 3; };}）。 */
public final class SwitchExpression extends Expression {
    SwitchExpression(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** かっこの中の、分ける元の式。 */
    public Expression wakeruShiki() {
        return part(switchExpression().expression(), Expression.class);
    }

    /** case（default を含む）を順に。 */
    public List<SwitchCase> cases() {
        return parts(SwitchCase.caseNodes(switchExpression()), SwitchCase.class);
    }

    private JavaParser.SwitchExpressionContext switchExpression() {
        return ((JavaParser.ExpressionSwitchContext) context).switchExpression();
    }
}
