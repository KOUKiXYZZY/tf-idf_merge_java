package jedit.ast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.Node;
import jedit.Rewriter;
import jedit.ast.expr.ArrayAccess;
import jedit.ast.expr.Assignment;
import jedit.ast.expr.ConstructorCall;
import jedit.ast.expr.Expression;
import jedit.ast.expr.MethodCall;
import jedit.ast.expr.ObjectCreation;
import jedit.ast.expr.Unary;
import jedit.parser.JavaParser;

/**
 * 構文のクラス（MethodCall、If など）すべての親。文法の木のノードを 1 つ指す（以下「指すノード」）。
 * text() と編集の範囲は、指すノードの範囲になる。同じ構文には常に同じオブジェクトが返る。
 * 構文としての親子（parent()、children()）は、文法の木の親子ではなく、いちばん近い外側・直接の内側の AstNode。
 */
public abstract class AstNode {
    protected final JavaSource source;
    protected final ParserRuleContext context;
    /** 構文としての親。Ast が木を作るときにつなぐ。CompilationUnit なら null。 */
    AstNode parent;
    /** 構文としての子。Ast が木を作るときに、出てくる順に足す。 */
    final List<AstNode> children = new ArrayList<>();
    /** node().remove() 以外の方法で消したか（markRemoved）。 */
    private boolean removed;

    protected AstNode(JavaSource source, ParserRuleContext context) {
        this.source = source;
        this.context = context;
    }

    /**
     * 子孫のうち kind のもの（Expression.class のような親のクラスも渡せる）を、出てくる順に返す。自分自身は含まない。
     * 同じ位置から始まるものは、外側が先。
     */
    public <T extends AstNode> List<T> find(Class<T> kind) {
        return find(kind, n -> true);
    }

    /** 子孫のうち kind のもので、条件に合うもの。 */
    public <T extends AstNode> List<T> find(Class<T> kind, Predicate<? super T> condition) {
        List<T> result = new ArrayList<>();
        collect(this, kind, condition, result);
        return result;
    }

    private static <T extends AstNode> void collect(AstNode parent, Class<T> kind, Predicate<? super T> condition,
                                                    List<T> result) {
        for (AstNode child : parent.children) {
            if (kind.isInstance(child)) {
                T found = kind.cast(child);
                if (condition.test(found)) {
                    result.add(found);
                }
            }
            collect(child, kind, condition, result);
        }
    }

    /** 構文としての親（いちばん近い外側の AstNode）。CompilationUnit なら null。 */
    public AstNode parent() {
        return parent;
    }

    /** 構文としての子（直接の内側の AstNode）を、出てくる順に。変更できないリスト。 */
    public List<AstNode> children() {
        return Collections.unmodifiableList(children);
    }

    /** いちばん近い祖先のうち kind のもの。自分自身は含まない。なければ null。 */
    public <T extends AstNode> T enclosing(Class<T> kind) {
        for (AstNode p = parent; p != null; p = p.parent) {
            if (kind.isInstance(p)) {
                return kind.cast(p);
            }
        }
        return null;
    }

    /** 元の記述（中の空白とコメントを含む）。 */
    public String text() {
        return node().text();
    }

    /** 元の記述の行番号（1 始まり）。 */
    public int line() {
        return node().line();
    }

    /** 指すノードの Node。文法の木に下りるときに使う。 */
    public Node node() {
        return source.node(context);
    }

    /**
     * この構文の記述を code に置き換える（Node.replace と同じ決まり）。
     * remove() と両方呼ばれたら、呼んだ順に関係なく remove() が優先する。
     */
    public AstNode replace(String code) {
        if (!removed) {
            node().replace(code);
        }
        return this;
    }

    /**
     * この構文の記述を other の元の記述で置き換える。this を返す。
     * 式を式で置き換えて意味が変わりうるとき（演算子の項など）は、other の記述をかっこで囲む。
     * 文そのものである式（{@code foo();} の {@code foo()}）、for の初期化・更新の式、ラムダ式の本体の式
     * （{@code v -> foo(v)} の {@code foo(v)}）は、文にできる式（呼び出し、new、代入、++ / --）でしか置き換えられない。
     * それ以外は UnsupportedOperationException。ラムダ式の本体は、値を返さないラムダ式なら文にできる式でなければならず、
     * どちらなのかは構文からはわからないため。値を返すラムダ式とわかっているなら replace(other.text()) を使う。
     * これらの場所では、かっこは付けない。
     */
    public AstNode replaceWith(AstNode other) {
        if (inStatementPosition() && !canBeStatement(other)) {
            throw unsupported("replaceWith", "with " + other.getClass().getSimpleName() + " (not a statement): " + other.text());
        }
        String code = other.text();
        return replace(needsParentheses(other) ? "(" + code + ")" : code);
    }

    /**
     * 文の書ける所にある式か: 文そのもの（{@code foo();} の {@code foo()}）か、for の初期化・更新の並びの要素
     * （{@code for (a(); ; i++)} の {@code a()} と {@code i++}。Java ではここも文にできる式しか書けない）か、
     * ラムダ式の本体の式（{@code v -> foo(v)} の {@code foo(v)}。値を返さないラムダ式では文にできる式しか書けず、
     * 値を返すかどうかは構文からはわからないので、文の書ける所として扱う）。
     */
    private boolean inStatementPosition() {
        if (!(this instanceof Expression)) {
            return false;
        }
        if (((Expression) this).statement() != null) {
            return true;
        }
        if (context.getParent() instanceof JavaParser.LambdaBodyContext) {
            return true;
        }
        ParserRuleContext list = context.getParent();
        return list instanceof JavaParser.ExpressionListContext
                && (list.getParent() instanceof JavaParser.ForInitContext
                || list.getParent() instanceof JavaParser.ForControlContext);
    }

    /** 式だけで文にできる種類か（呼び出し、new、代入、++ / --）。 */
    private static boolean canBeStatement(AstNode node) {
        if (node instanceof Unary) {
            String operator = ((Unary) node).operator();
            return operator.equals("++") || operator.equals("--");
        }
        return node instanceof MethodCall || node instanceof ConstructorCall || node instanceof ObjectCreation
                || node instanceof Assignment;
    }

    /**
     * this を other で置き換えるとき、other をかっこで囲むか。
     * this が演算子などの式の部品（添字と代入の右辺を除く）で、other がそれ自身で 1 つにまとまった形（名前、呼び出し、. や [] の参照など）でないとき。
     */
    private boolean needsParentheses(AstNode other) {
        if (!(this instanceof Expression) || !(other instanceof Expression)
                || !(context.getParent() instanceof JavaParser.ExpressionContext)) {
            return false;
        }
        AstNode outer = source.astTree().at(context.getParent());
        if (outer instanceof ArrayAccess && ((ArrayAccess) outer).index() == this
                || outer instanceof Assignment && ((Assignment) outer).value() == this) {
            return false;
        }
        ParserRuleContext o = other.context;
        return !(o instanceof JavaParser.PrimaryExpressionContext
                || o instanceof JavaParser.SquareBracketExpressionContext
                || o instanceof JavaParser.MemberReferenceExpressionContext
                || o instanceof JavaParser.MethodCallExpressionContext);
    }

    /**
     * remove() を node().remove() 以外の方法で行ったことを覚える。
     * それまでの置き換えを取り消し、以後の replace / replaceWith は記録しない（remove が優先する決まりを Node と同じにする）。
     */
    protected final void markRemoved() {
        removed = true;
        node().replace(null);
    }

    /** この構文を消す。この種類ではできないので UnsupportedOperationException。 */
    public void remove() {
        throw unsupported("remove");
    }

    /** この構文の前に入れる。この種類ではできないので UnsupportedOperationException。 */
    public AstNode insertBefore(String code) {
        throw unsupported("insertBefore");
    }

    /** この構文の後ろに入れる。この種類ではできないので UnsupportedOperationException。 */
    public AstNode insertAfter(String code) {
        throw unsupported("insertAfter");
    }

    protected final UnsupportedOperationException unsupported(String operation) {
        return new UnsupportedOperationException(operation + " is not supported for " + getClass().getSimpleName());
    }

    /** この場所ではできない操作の例外。reason はできない理由。 */
    protected final UnsupportedOperationException unsupported(String operation, String reason) {
        return new UnsupportedOperationException(operation + " is not supported for "
                + getClass().getSimpleName() + " " + reason);
    }

    /** context を指す AstNode が kind なら、それを返す。context が null か、そうでなければ null。 */
    protected final <T extends AstNode> T part(ParserRuleContext context, Class<T> kind) {
        if (context == null) {
            return null;
        }
        AstNode node = source.astTree().at(context);
        return kind.isInstance(node) ? kind.cast(node) : null;
    }

    /** 内部用。各 context について part を取り、null になるものは飛ばした並び。 */
    public final <T extends AstNode> List<T> parts(List<? extends ParserRuleContext> contexts, Class<T> kind) {
        List<T> result = new ArrayList<>();
        for (ParserRuleContext c : contexts) {
            T node = part(c, kind);
            if (node != null) {
                result.add(node);
            }
        }
        return result;
    }

    /** 自分で持つ編集を rw に流す。流したら true。ここでは何も持たないので false。 */
    protected boolean apply(Rewriter rw) {
        return false;
    }
}
