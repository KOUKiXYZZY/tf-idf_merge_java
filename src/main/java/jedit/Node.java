package jedit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.ast.AstNode;
import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;

/**
 * 構文木のノード 1 つ。種類（JavaParser.StatementContext など）で探し、親子をたどり、
 * 置き換える・消す・前後に足す。編集は JavaSource.text() でまとめて適用される。
 */
public final class Node {
    private final JavaSource source;
    private final ParserRuleContext context;
    private String replacement;
    private boolean removed;
    private final List<String> before = new ArrayList<>();
    private final List<String> after = new ArrayList<>();

    Node(JavaSource source, ParserRuleContext context) {
        this.source = source;
        this.context = context;
    }

    /** 構文木のノード。型の解決（Resolution.typeOf）などに渡す。 */
    public ParserRuleContext context() {
        return context;
    }

    /** このノードが指定した種類か。 */
    public boolean is(Class<? extends ParserRuleContext> kind) {
        return kind.isInstance(context);
    }

    /** 元の記述（中の空白とコメントを含む）。 */
    public String text() {
        if (context.getStop() == null || context.getStop().getStopIndex() < context.getStart().getStartIndex()) {
            return "";
        }
        return source.originalText().substring(context.getStart().getStartIndex(),
                context.getStop().getStopIndex() + 1);
    }

    /** 元の記述の行番号（1 始まり）。 */
    public int line() {
        return context.getStart().getLine();
    }

    /** 親のノード。根なら null。 */
    public Node parent() {
        return context.getParent() == null ? null : source.node(context.getParent());
    }

    /** 直接の子のノード。 */
    public List<Node> children() {
        List<Node> result = new ArrayList<>();
        if (context.children != null) {
            for (ParseTree child : context.children) {
                if (child instanceof ParserRuleContext) {
                    ParserRuleContext p = (ParserRuleContext) child;
                    result.add(source.node(p));
                }
            }
        }
        return result;
    }

    /**
     * このノードを指す構文のクラス（MethodCall、If など）。このノードを指すものがなければ、これを含むいちばん内側のもの。
     * ファイル全体のノードなら CompilationUnit。
     */
    public AstNode ast() {
        return source.astTree().enclosing(context);
    }

    /**
     * このノードがメソッド呼び出し、または new による生成なら、その CallEdit（calls() / creations() が返すものと同じ）。
     * 名前は call().name() で取れる。それ以外のノードなら null。
     * 呼び出しそのもののノード（findAll(JavaParser.MethodCallContext.class) や CallEdit.node() で取れるもの）だけが対象で、
     * それを含む式や文では null。
     */
    public CallEdit call() {
        return source.callAt(context);
    }

    /**
     * このノードを囲んでいる、いちばん近いメソッドまたはコンストラクタ（methods() / constructors() が返すものと同じ）。
     * フィールドの初期値や初期化子の中など、メソッドの外なら null。
     * 無名クラスのメソッドの中なら、そのメソッド。ラムダ式の中なら、ラムダ式を書いたメソッド。
     */
    public MethodEdit enclosingMethod() {
        for (ParserRuleContext p = context.getParent(); p != null; p = p.getParent()) {
            MethodEdit m = source.methodAt(p);
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    /**
     * このノードを囲んでいる、いちばん近い名前のある型の宣言
     * （クラス、インターフェース、enum、record のどれか。is(...) で見分けられる）。なければ null。
     * 無名クラスの中なら、外側の名前のあるクラス。メソッドの中で宣言したクラスの中なら、そのクラス。
     */
    public Node enclosingClass() {
        for (ParserRuleContext p = context.getParent(); p != null; p = p.getParent()) {
            if (Declarations.isType(p)) {
                return source.node(p);
            }
        }
        return null;
    }

    /** enclosingClass() の名前。なければ空文字列（MethodEdit などの enclosingClassName() と同じ）。 */
    public String enclosingClassName() {
        return JavaSource.enclosingClassName(context);
    }

    /** 指定した種類の、最も近い祖先。なければ null。 */
    public Node ancestor(Class<? extends ParserRuleContext> kind) {
        for (ParserRuleContext p = context.getParent(); p != null; p = p.getParent()) {
            if (kind.isInstance(p)) {
                return source.node(p);
            }
        }
        return null;
    }

    /** 指定した種類の子孫を、出てくる順に返す（自分自身は含まない）。 */
    public List<Node> findAll(Class<? extends ParserRuleContext> kind) {
        return findAll(kind, n -> true);
    }

    /** 指定した種類で、条件に合う子孫。 */
    public List<Node> findAll(Class<? extends ParserRuleContext> kind, Predicate<Node> condition) {
        List<Node> result = new ArrayList<>();
        collect(context, kind, condition, result);
        return result;
    }

    /** 子孫の文（ブロックの中の文と、ローカル変数の宣言）。入れ子のブロックの中も含む。 */
    public List<Node> statements() {
        return findAll(JavaParser.BlockStatementContext.class);
    }

    private void collect(ParserRuleContext parent, Class<? extends ParserRuleContext> kind,
                         Predicate<Node> condition, List<Node> result) {
        if (parent.children == null) {
            return;
        }
        for (ParseTree child : parent.children) {
            if (child instanceof ParserRuleContext) {
                ParserRuleContext p = (ParserRuleContext) child;
                if (kind.isInstance(p)) {
                    Node node = source.node(p);
                    if (condition.test(node)) {
                        result.add(node);
                    }
                }
                collect(p, kind, condition, result);
            }
        }
    }

    /** if 文を条件で選ぶ（else if の if も 1 つとして数える）。 */
    public StatementQuery ifs() {
        return new StatementQuery(this, StatementQuery.Kind.IF);
    }

    /** while 文を条件で選ぶ（do-while は含まない）。 */
    public StatementQuery whiles() {
        return new StatementQuery(this, StatementQuery.Kind.WHILE);
    }

    /** for 文を条件で選ぶ（拡張 for 文を含む）。 */
    public StatementQuery fors() {
        return new StatementQuery(this, StatementQuery.Kind.FOR);
    }

    /** このノードの記述を置き換える。複数行なら、2 行目以降をこのノードの行のインデントに合わせる。 */
    public Node replace(String code) {
        this.replacement = code;
        return this;
    }

    /**
     * このノードを消す。その行にほかに何もなければ行ごと消す。
     * else の後ろの文（else if など）なら else も一緒に消し、ほかの文の波かっこなしの本体なら {} に置き換える。
     */
    public void remove() {
        removed = true;
    }

    /** このノードの前に入れる。ノードが行の先頭にあれば新しい行として、行の途中なら同じ行に入れる。 */
    public Node insertBefore(String code) {
        before.add(code);
        return this;
    }

    /** このノードの後に入れる。ノードが行の先頭にあれば新しい行として、行の途中なら同じ行に入れる。 */
    public Node insertAfter(String code) {
        after.add(code);
        return this;
    }

    boolean hasEdits() {
        return removed || replacement != null || !before.isEmpty() || !after.isEmpty();
    }

    /** 置き換えるか消すか。内側のノードの編集を捨てるかどうかの判定に使う。 */
    boolean replacesText() {
        return removed || replacement != null;
    }

    void apply(Rewriter rw) {
        Layout layout = source.layout;
        String nl = layout.newline;
        int start = context.getStart().getTokenIndex();
        int stop = context.getStop().getTokenIndex();
        String indent = layout.lineIndent(context.getStart());
        boolean startsLine = start == 0 || (isSpace(start - 1)
                && (source.tokens.get(start - 1).getText().indexOf('\n') >= 0 || start == 1));

        // このノードの後ろ、同じ行に何が続くか
        int next = stop + 1;
        while (isSpace(next) && source.tokens.get(next).getText().indexOf('\n') < 0) {
            next++;
        }
        Token following = source.tokens.get(next);
        boolean endsLine = following.getType() == Token.EOF
                || (following.getType() == JavaLexer.WS && following.getText().indexOf('\n') >= 0);

        for (String code : before) {
            rw.insertBefore(start, startsLine ? fit(code, indent) + nl + indent : Compat.strip(code) + " ");
        }
        if (removed && context instanceof JavaParser.StatementContext
                && context.getParent() instanceof JavaParser.StatementContext) {
            if (((JavaParser.StatementContext) context.getParent()).ELSE() != null && ((JavaParser.StatementContext) context.getParent()).statement(1) == context) {
                // else の後ろの文: 直前の文の終わりの次から消す（else とその前の空白も）
                int previous = ((JavaParser.StatementContext) context.getParent()).ELSE().getSymbol().getTokenIndex() - 1;
                while (source.tokens.get(previous).getChannel() != Token.DEFAULT_CHANNEL) {
                    previous--;
                }
                rw.delete(previous + 1, stop);
            } else {
                rw.replace(start, stop, "{}"); // ほかの文の本体そのもの
            }
        } else if (removed) {
            if (startsLine && endsLine && start > 0) {
                // 行ごと消す: 直前の空白から、この行のぶん（最後の改行とインデント）を取り除く
                String lead = source.tokens.get(start - 1).getText();
                int cut = Math.max(lead.lastIndexOf('\n'), 0);
                if (cut > 0 && lead.charAt(cut - 1) == '\r') {
                    cut--;
                }
                rw.replace(start - 1, start - 1, lead.substring(0, cut));
                rw.delete(start, stop);
            } else if (following.getType() != Token.EOF && !endsLine) {
                rw.delete(start, next - 1); // 同じ行に続くものがある: 間の空白も消す
            } else {
                rw.delete(start, stop);
            }
        } else if (replacement != null) {
            rw.replace(start, stop, fit(replacement, indent));
        }
        if (!after.isEmpty()) {
            if (startsLine) {
                // 行末のコメントの後ろ、次の行の前に入れる
                int p = stop + 1;
                while (source.tokens.get(p).getChannel() != Token.DEFAULT_CHANNEL
                        && !(source.tokens.get(p).getType() == JavaLexer.WS
                        && source.tokens.get(p).getText().indexOf('\n') >= 0)) {
                    p++;
                }
                Token t = source.tokens.get(p);
                if (t.getChannel() != Token.DEFAULT_CHANNEL || t.getType() == Token.EOF) {
                    for (String code : after) {
                        rw.insertBefore(p, nl + indent + fit(code, indent));
                    }
                    return;
                }
            }
            for (String code : after) {
                rw.insertBefore(stop + 1, " " + Compat.strip(code));
            }
        }
    }

    /**
     * 内部用。差し込むコードの 2 行目以降を、このノードの行のインデントに合わせる。
     * 最後の行がすでにそのインデント以上に字下げされているなら（text() で取った記述を加工して戻すとき）、足さない。
     * 宣言の前への挿入（Decl.insertBefore）も同じ書式にするため、Node の外からも呼べる。
     */
    public String fit(String code, String indent) {
        String[] lines = Compat.strip(code).split("\\R", -1);
        // 最後の行で見分ける: 途中の行は、行頭に置かれたコメントなどで当てにならない
        boolean absolute = !indent.isEmpty() && lines.length > 1
                && width(lines[lines.length - 1]) >= width(indent);
        return absolute ? String.join(source.layout.newline, lines) : source.layout.reindent(code, indent);
    }

    /** 行頭の空白の見た目の幅（タブは 4 桁ごとの位置まで）。タブと空白が混ざったファイルでも比べられるように。 */
    private static int width(String line) {
        int w = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\t') {
                w = (w / 4 + 1) * 4;
            } else if (c == ' ') {
                w++;
            } else {
                break;
            }
        }
        return w;
    }

    private boolean isSpace(int index) {
        return index >= 0 && index < source.tokens.size() && source.tokens.get(index).getType() == JavaLexer.WS;
    }
}
