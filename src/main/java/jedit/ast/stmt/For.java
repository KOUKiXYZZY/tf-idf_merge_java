package jedit.ast.stmt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/** 古い形の for 文（{@code for (初期化; 条件; 更新)}）。{@code for (T x : xs)} は ForEach。 */
public final class For extends Statement {
    For(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 初期化。宣言なら Variable の並び（型は Variable.type()）、式なら式の並び。なければ空。 */
    public List<AstNode> init() {
        JavaParser.ForInitContext init = control().forInit();
        if (init == null) {
            return new ArrayList<>();
        }
        if (init.expressionList() != null) {
            return parts(init.expressionList().expression(), AstNode.class);
        }
        JavaParser.LocalVariableDeclarationContext d = init.localVariableDeclaration();
        if (d.variableDeclarators() == null) {
            return parts(Collections.singletonList(d), AstNode.class); // var の形
        }
        return parts(d.variableDeclarators().variableDeclarator(), AstNode.class);
    }

    /** 条件の式。なければ null。 */
    public Expression condition() {
        return part(control().expression(), Expression.class);
    }

    /** 更新の式を順に。なければ空。 */
    public List<Expression> update() {
        JavaParser.ExpressionListContext update = control().forUpdate;
        if (update == null) {
            return new ArrayList<>();
        }
        return parts(update.expression(), Expression.class);
    }

    /** 繰り返す文。 */
    public Statement body() {
        return part(statementContext().statement(0), Statement.class);
    }

    private JavaParser.ForControlContext control() {
        return statementContext().forControl();
    }
}
