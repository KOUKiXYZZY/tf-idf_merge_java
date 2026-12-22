package jedit.ast.stmt;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.parser.JavaParser;

/**
 * 内部用。文と、文の部品（catch、try の資源、switch の case）のノードから、それを指すクラスを決める。
 *
 * 文（statement）は先頭のキーワードなどで分ける。ローカル変数の宣言とローカルの型は、; を含めるため blockStatement を指す。
 * ブロックは、文として書かれた所（statement の blockLabel）では statement を、ほか（メソッドの本体、try の本体など）では block を指す。
 */
public final class AstStatements {
    private AstStatements() {
    }

    /** 内部用。文か文の部品のノードなら対応するクラス。違えば null。 */
    public static AstNode create(JavaSource source, ParserRuleContext context) {
        if (context instanceof JavaParser.StatementContext) {
            return statement(source, (JavaParser.StatementContext) context);
        }
        if (context instanceof JavaParser.BlockStatementContext) {
            JavaParser.BlockStatementContext b = (JavaParser.BlockStatementContext) context;
            if (b.localVariableDeclaration() != null) {
                return new LocalVariable(source, context);
            }
            if (b.localTypeDeclaration() != null) {
                return new LocalTypeStatement(source, context);
            }
            return null; // 中の statement が文になる
        }
        if (context instanceof JavaParser.BlockContext) {
            ParserRuleContext parent = context.getParent();
            boolean written = parent instanceof JavaParser.StatementContext
                    && ((JavaParser.StatementContext) parent).blockLabel == context;
            return written ? null : new Block(source, context); // 文として書かれたものは外側の statement が Block
        }
        if (context instanceof JavaParser.CatchClauseContext) {
            return new CatchClause(source, context);
        }
        if (context instanceof JavaParser.ResourceContext) {
            return new Resource(source, context);
        }
        if (context instanceof JavaParser.SwitchBlockStatementGroupContext
                || context instanceof JavaParser.SwitchLabeledRuleContext) {
            return new SwitchCase(source, context);
        }
        if (context instanceof JavaParser.SwitchLabelContext) {
            // switchBlockStatementGroup の中のラベルは、そのグループの SwitchCase の一部
            return context.getParent() instanceof JavaParser.StatementContext ? new SwitchCase(source, context) : null;
        }
        return null;
    }

    /** statement のノードを、先頭の子で分ける。 */
    private static Statement statement(JavaSource source, JavaParser.StatementContext s) {
        if (s.blockLabel != null) {
            return new Block(source, s);
        }
        if (s.statementExpression != null) {
            return new ExpressionStatement(source, s);
        }
        if (s.identifierLabel != null) {
            return new Labeled(source, s);
        }
        if (s.switchExpression() != null) {
            return new Switch(source, s);
        }
        ParseTree first = s.getChild(0);
        if (!(first instanceof TerminalNode)) {
            return null;
        }
        switch (((TerminalNode) first).getSymbol().getType()) {
            case JavaParser.ASSERT:
                return new Assert(source, s);
            case JavaParser.IF:
                return new If(source, s);
            case JavaParser.FOR:
                return s.forControl().enhancedForControl() != null ? new ForEach(source, s) : new For(source, s);
            case JavaParser.WHILE:
                return new While(source, s);
            case JavaParser.DO:
                return new DoWhile(source, s);
            case JavaParser.TRY:
                return new Try(source, s);
            case JavaParser.SWITCH:
                return new Switch(source, s);
            case JavaParser.SYNCHRONIZED:
                return new Synchronized(source, s);
            case JavaParser.RETURN:
                return new Return(source, s);
            case JavaParser.THROW:
                return new Throw(source, s);
            case JavaParser.BREAK:
                return new Break(source, s);
            case JavaParser.CONTINUE:
                return new Continue(source, s);
            case JavaParser.YIELD:
                return new Yield(source, s);
            case JavaParser.SEMI:
                return new Empty(source, s);
            default:
                return null;
        }
    }

    /**
     * blockStatement の並びを、それぞれの文を指すノードの並びにする。ローカル変数の宣言とローカルの型は blockStatement 自身、
     * ほかは中の statement。
     */
    static List<ParserRuleContext> statementNodes(List<JavaParser.BlockStatementContext> blockStatements) {
        List<ParserRuleContext> nodes = new ArrayList<>();
        for (JavaParser.BlockStatementContext b : blockStatements) {
            nodes.add(b.statement() != null ? b.statement() : b);
        }
        return nodes;
    }
}
