package jedit;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/**
 * ブロック（{@code { ... }}）。文として書かれたものは statement のノードを、
 * メソッドの本体、try の本体、ラムダ式の本体など文として書かれていないものは block のノードを指す。
 */
public final class Block extends Statement {
    Block(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 中の文を順に（ローカル変数の宣言とローカルの型を含む）。 */
    public List<Statement> statements() {
        return parts(AstStatements.statementNodes(block().blockStatement()), Statement.class);
    }

    private JavaParser.BlockContext block() {
        if (context instanceof JavaParser.StatementContext) {
            return statementContext().blockLabel;
        }
        return (JavaParser.BlockContext) context;
    }
}
