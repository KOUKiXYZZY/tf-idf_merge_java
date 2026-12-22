package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/** 拡張 for 文（{@code for (T x : xs)}）。 */
public final class ForEach extends Statement {
    ForEach(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 変数の名前。 */
    public String variableName() {
        return control().variableDeclaratorId().identifier().getText();
    }

    /** 変数の型。{@code var} なら null。 */
    public Type variableType() {
        return part(control().typeType(), Type.class);
    }

    /** 繰り返す対象の式（: の後ろ）。 */
    public Expression iterable() {
        return part(control().expression(), Expression.class);
    }

    /** 繰り返す文。 */
    public Statement body() {
        return part(statementContext().statement(0), Statement.class);
    }

    private JavaParser.EnhancedForControlContext control() {
        return statementContext().forControl().enhancedForControl();
    }
}
