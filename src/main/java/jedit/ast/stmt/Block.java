package jedit.ast.stmt;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.BlockInserts;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.Rewriter;
import jedit.parser.JavaParser;

/**
 * ブロック（{@code { ... }}）。文として書かれたものは statement のノードを、
 * メソッドの本体、try の本体、ラムダ式の本体など文として書かれていないものは block のノードを指す。
 */
public final class Block extends Statement {
    /** メソッド以外のブロックへの、先頭・末尾に入れる文。apply で流す。 */
    private final List<String> startStatements = new ArrayList<>();
    private final List<String> endStatements = new ArrayList<>();

    Block(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 中の文を順に（ローカル変数の宣言とローカルの型を含む）。 */
    public List<Statement> statements() {
        return parts(AstStatements.statementNodes(block().blockStatement()), Statement.class);
    }

    /**
     * ブロックの先頭に文を入れる。メソッドかコンストラクタの本体なら MethodEdit.insertAtStart に回す。
     * 改行とインデントは MethodEdit.insertAtStart と同じ決まり。
     */
    public Block insertAtStart(String code) {
        MethodEdit method = method();
        if (method != null) {
            method.insertAtStart(code);
        } else {
            startStatements.add(code);
        }
        return this;
    }

    /**
     * ブロックの末尾に文を入れる。メソッドかコンストラクタの本体なら MethodEdit.insertAtEnd に回す。
     * 改行とインデントは MethodEdit.insertAtEnd と同じ決まり。
     */
    public Block insertAtEnd(String code) {
        MethodEdit method = method();
        if (method != null) {
            method.insertAtEnd(code);
        } else {
            endStatements.add(code);
        }
        return this;
    }

    /** このブロックが本体になっているメソッドかコンストラクタの MethodEdit。違えば null。 */
    private MethodEdit method() {
        if (!(context instanceof JavaParser.BlockContext)) {
            return null;
        }
        ParserRuleContext owner = context.getParent();
        if (owner instanceof JavaParser.MethodBodyContext) {
            owner = owner.getParent();
        }
        return source.methodAt(owner);
    }

    @Override
    protected boolean apply(Rewriter rw) {
        if (startStatements.isEmpty() && endStatements.isEmpty()) {
            return false;
        }
        BlockInserts.apply(source, rw, block(), startStatements, endStatements);
        return true;
    }

    private JavaParser.BlockContext block() {
        if (context instanceof JavaParser.StatementContext) {
            return statementContext().blockLabel;
        }
        return (JavaParser.BlockContext) context;
    }
}
