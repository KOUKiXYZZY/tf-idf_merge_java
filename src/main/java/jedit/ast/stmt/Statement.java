package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.parser.JavaParser;

/**
 * 文すべての親。指すノードは文法の statement のノード。
 * ただしローカル変数の宣言とローカルの型は blockStatement（末尾の ; を含めるため）、
 * 文として書かれていない Block（メソッドの本体など）は block のノードを指す。
 *
 * remove()、insertBefore、insertAfter でできることは、文の置き場所で決まる:
 * 文が並ぶ所（ブロックの直下、{@code case A:} の下）ならどれもできる。ほかの文の本体（{@code if (x) foo();} の {@code foo();}）なら
 * remove() だけ（{@code {}} にする）。{@code case A ->} の右側なら、switch 文での remove() だけ（{@code {}} にする）。
 * 文として書かれていない Block では、どれもできない。できないときは UnsupportedOperationException。
 */
public abstract class Statement extends AstNode {
    /** 文の置き場所。 */
    private enum Place {
        /** 文が並ぶ所（block、switchBlockStatementGroup、: で書かれた switchLabeledRule の下）。 */
        LIST,
        /** ほかの文の本体（if、for、while、do、ラベルの後ろ）。 */
        BODY,
        /** -> で書かれた switchLabeledRule の右側。 */
        ARROW,
        /** 文として書かれていない Block（メソッドの本体、try の本体、ラムダ式の本体など）。 */
        NOT_WRITTEN
    }

    Statement(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 指すノードを statement のノードとして返す。statement を指すクラスだけが使う。 */
    final JavaParser.StatementContext statementContext() {
        return (JavaParser.StatementContext) context;
    }

    /**
     * この文を消す。その行にほかに何もなければ行ごと消す。else の後ろの文なら else も一緒に消し、
     * ほかの文の波かっこなしの本体や、switch 文の {@code case A ->} の右側なら {@code {}} にする。
     * switch 式の {@code case A ->} の右側と、文として書かれていない Block は UnsupportedOperationException。
     */
    @Override
    public void remove() {
        switch (place()) {
            case LIST:
            case BODY:
                node().remove();
                return;
            case ARROW:
                ParserRuleContext rule = blockStatement().getParent().getParent();
                if (!(rule.getParent().getParent() instanceof JavaParser.StatementContext)) {
                    throw unsupported("remove", "on the right of -> in a switch expression (the case needs a value)");
                }
                markRemoved();
                node().replace("{}");
                return;
            default:
                throw unsupported("remove", "that is not written as a statement");
        }
    }

    /** この文の前に入れる。文が並ぶ所にあるときだけで、ほかは UnsupportedOperationException。 */
    @Override
    public AstNode insertBefore(String code) {
        requireList("insertBefore");
        node().insertBefore(code);
        return this;
    }

    /** この文の後ろに入れる。文が並ぶ所にあるときだけで、ほかは UnsupportedOperationException。 */
    @Override
    public AstNode insertAfter(String code) {
        requireList("insertAfter");
        node().insertAfter(code);
        return this;
    }

    private void requireList(String operation) {
        switch (place()) {
            case LIST:
                return;
            case BODY:
                throw unsupported(operation, "as the body of another statement (no braces to keep both)");
            case ARROW:
                throw unsupported(operation, "on the right of -> in a switch");
            default:
                throw unsupported(operation, "that is not written as a statement");
        }
    }

    /** 文法の blockStatement のノード。文として書かれていない Block と、ほかの文の本体では null。 */
    private ParserRuleContext blockStatement() {
        if (context instanceof JavaParser.BlockStatementContext) {
            return context; // ローカル変数の宣言とローカルの型
        }
        ParserRuleContext parent = context.getParent();
        return parent instanceof JavaParser.BlockStatementContext ? parent : null;
    }

    /** 文が並ぶ所（ブロックの直下、{@code case A:} の下）にあるか。 */
    final boolean inList() {
        return place() == Place.LIST;
    }

    private Place place() {
        if (context instanceof JavaParser.BlockContext) {
            return Place.NOT_WRITTEN;
        }
        ParserRuleContext blockStatement = blockStatement();
        if (blockStatement == null) {
            return Place.BODY; // 親が statement
        }
        ParserRuleContext list = blockStatement.getParent();
        if (list instanceof JavaParser.SwitchRuleOutcomeContext
                && ((JavaParser.SwitchLabeledRuleContext) list.getParent()).ARROW() != null) {
            return Place.ARROW;
        }
        return Place.LIST;
    }
}
