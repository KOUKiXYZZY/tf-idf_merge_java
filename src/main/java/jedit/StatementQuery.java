package jedit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import jedit.parser.JavaParser;

/**
 * if 文・while 文・for 文を条件で選ぶ。ifs() / whiles() / fors() で作り、条件を足して絞り、
 * list() で取り出すか remove() で文ごと消す。条件を足すたびに新しいものを返す。
 *
 * 記述は、空白・改行・コメントを取り除いてから比べる。
 */
public final class StatementQuery {
    enum Kind { IF, WHILE, FOR }

    private final Node root;
    private final Kind kind;
    private final List<Predicate<Node>> filters;

    StatementQuery(Node root, Kind kind) {
        this(root, kind, Compat.listOf());
    }

    private StatementQuery(Node root, Kind kind, List<Predicate<Node>> filters) {
        this.root = root;
        this.kind = kind;
        this.filters = filters;
    }

    /** かっこの中が code と同じもの。for 文は、かっこの中の全体（int i = 0; i < n; i++ など）。 */
    public StatementQuery condition(String code) {
        String wanted = kuuhakuWoToru(code);
        return where(n -> header(n).equals(wanted));
    }

    /** かっこの中の全体が正規表現に一致するもの。空白を取り除いた記述に当てる。 */
    public StatementQuery conditionMatches(String regex) {
        Pattern pattern = Pattern.compile(regex);
        return where(n -> pattern.matcher(header(n)).matches());
    }

    /** 中身が code と同じもの。本体がブロックなら { } の内側と比べる。if 文の else 側は見ない。 */
    public StatementQuery body(String code) {
        String wanted = kakkoWoToru(kuuhakuWoToru(code));
        return where(n -> body(n).equals(wanted));
    }

    /** 中身の全体が正規表現に一致するもの。空白を取り除いた記述に当てる。 */
    public StatementQuery bodyMatches(String regex) {
        Pattern pattern = Pattern.compile(regex);
        return where(n -> pattern.matcher(body(n)).matches());
    }

    /** 自分で書いた条件に合うもの。 */
    public StatementQuery where(Predicate<Node> condition) {
        List<Predicate<Node>> more = new ArrayList<>(filters);
        more.add(condition);
        return new StatementQuery(root, kind, more);
    }

    /** 条件に合った文を、出てくる順に返す。 */
    public List<Node> list() {
        return root.findAll(JavaParser.StatementContext.class, n -> {
            JavaParser.StatementContext st = (JavaParser.StatementContext) n.context();
            boolean ofKind;
            switch (kind) {
                case IF:
                    ofKind = st.IF() != null;
                    break;
                case WHILE:
                    ofKind = st.WHILE() != null && st.DO() == null;
                    break;
                default:
                    ofKind = st.FOR() != null;
                    break;
            }
            return ofKind && filters.stream().allMatch(f -> f.test(n));
        });
    }

    /** 条件に合った文の個数。 */
    public int count() {
        return list().size();
    }

    /** 条件に合った文を、else も中身も含めて文ごと消す。消した個数を返す。 */
    public int remove() {
        List<Node> found = list();
        found.forEach(Node::remove);
        return found.size();
    }

    private static String header(Node n) {
        JavaParser.StatementContext st = (JavaParser.StatementContext) n.context();
        return st.FOR() != null ? st.forControl().getText() : st.expression(0).getText();
    }

    private static String body(Node n) {
        return kakkoWoToru(((JavaParser.StatementContext) n.context()).statement(0).getText());
    }

    private static String kuuhakuWoToru(String code) {
        return code.replaceAll("\\s+", "");
    }

    private static String kakkoWoToru(String code) {
        return code.startsWith("{") && code.endsWith("}") ? code.substring(1, code.length() - 1) : code;
    }
}
