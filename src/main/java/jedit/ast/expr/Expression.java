package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.stmt.ExpressionStatement;
import jedit.parser.JavaParser;

/** 式すべての親。指すノードは文法の expression のノード。 */
public abstract class Expression extends AstNode {
    Expression(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** この式がそのまま文になっていれば（{@code foo();} の {@code foo()}）、その ExpressionStatement。違えば null。 */
    public ExpressionStatement statement() {
        ParserRuleContext parent = context.getParent();
        if (parent instanceof JavaParser.StatementContext
                && ((JavaParser.StatementContext) parent).statementExpression == context) {
            return part(parent, ExpressionStatement.class);
        }
        return null;
    }

    /**
     * この式を消す。文そのもの（{@code foo();} の {@code foo()}）なら、その文を消す（Statement.remove の決まりに従う）。
     * メソッド呼び出しか new の実引数なら、カンマごと消す（CallEdit.removeArgument に回す）。
     * それ以外（初期値、演算子の項、ラムダ式の本体など）は UnsupportedOperationException。
     */
    @Override
    public void remove() {
        ExpressionStatement statement = statement();
        if (statement != null) {
            statement.remove();
            return;
        }
        ParserRuleContext list = context.getParent();
        if (list instanceof JavaParser.ExpressionListContext
                && list.getParent() instanceof JavaParser.ArgumentsContext) {
            ParserRuleContext call = list.getParent().getParent();
            if (call instanceof JavaParser.ClassCreatorRestContext) {
                call = call.getParent(); // new の CallEdit は creator / innerCreator に付く
            }
            CallEdit edit = source.callAt(call);
            if (edit != null) {
                edit.removeArgument(((JavaParser.ExpressionListContext) list).expression().indexOf(context));
                markRemoved();
                return;
            }
        }
        throw unsupported("remove", "here (only a statement or an argument of a call can be removed)");
    }

    /** 呼び出しの編集 edit。null（{@code <T>this(...)} など、CallEdit のない形）なら UnsupportedOperationException。 */
    final CallEdit requireEdit(CallEdit edit, String operation) {
        if (edit == null) {
            throw unsupported(operation, "in this form: " + text());
        }
        return edit;
    }
}
