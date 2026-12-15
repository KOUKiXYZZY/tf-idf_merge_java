package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/**
 * 文すべての親。指すノードは文法の statement のノード。
 * ただしローカル変数の宣言とローカルの型は blockStatement（末尾の ; を含めるため）、
 * 文として書かれていない Block（メソッドの本体など）は block のノードを指す。
 */
public abstract class Statement extends AstNode {
    Statement(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 指すノードを statement のノードとして返す。statement を指すクラスだけが使う。 */
    final JavaParser.StatementContext statementContext() {
        return (JavaParser.StatementContext) context;
    }
}
