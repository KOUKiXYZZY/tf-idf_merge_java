package jedit.ast.stmt;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/**
 * switch 文。{@code case A:} の古い形も、switch 式の形（{@code case A ->} など）を文として書いたものも、このクラスになる。
 * 式の形の後ろに ; を付けて書いたもの（{@code switch (v) { ... };}）は、文法では式の文として読まれるので、
 * SwitchExpression を持つ ExpressionStatement になる。
 */
public final class Switch extends Statement {
    Switch(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** かっこの中の、分ける元の式。 */
    public Expression wakeruShiki() {
        JavaParser.SwitchExpressionContext e = statementContext().switchExpression();
        return part(e != null ? e.expression() : statementContext().expression(0), Expression.class);
    }

    /** case（default を含む）を順に。 */
    public List<SwitchCase> cases() {
        JavaParser.SwitchExpressionContext e = statementContext().switchExpression();
        return parts(SwitchCase.caseNodes(e != null ? e : statementContext()), SwitchCase.class);
    }
}
