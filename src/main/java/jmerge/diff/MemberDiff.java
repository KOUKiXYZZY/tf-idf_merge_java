package jmerge.diff;

import jedit.Compat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.FieldEdit;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.Node;
import jedit.parser.JavaParser;
import jmerge.Options;
import jmerge.region.Marker;
import jmerge.region.Region;
import jmerge.region.Regions;

/**
 * 2 つの Java ソースを、メソッド・コンストラクタ・フィールドの単位で比べてマージする。
 * 組ごとに takeLeft() / drop() を呼び、result() で right を土台にした結果を取り出す。
 * 渡したソースは変更しない（そのときの text() を読み直して使う）。
 */
public final class MemberDiff {
    final Options options;
    private final String rightText;
    final JavaSource left;
    final JavaSource right;
    final Regions leftRegions;
    final Regions rightRegions;
    final Map<String, int[]> rightClasses; // クラス名 → 最初の行と最後の行
    private final List<MemberPair> pairs = new ArrayList<>();

    private MemberDiff(JavaSource left, JavaSource right, Options options) {
        this.options = options;
        String leftText = left.text();
        this.rightText = right.text();
        this.left = parse(leftText);
        this.right = parse(rightText);
        this.leftRegions = Regions.parse(leftText);
        this.rightRegions = Regions.parse(rightText);
        this.rightClasses = classes(this.right);
        pair(Member.collect(this.left), Member.collect(this.right));
    }

    public static MemberDiff of(JavaSource left, JavaSource right) {
        return new MemberDiff(left, right, Options.defaults());
    }

    public static MemberDiff of(JavaSource left, JavaSource right, Options options) {
        return new MemberDiff(left, right, options);
    }

    /** 内部用。禁止領域の印を、メンバーの直前に続くコメントとして扱わないようにして解析する。 */
    public static JavaSource parse(String text) {
        JavaSource source = JavaSource.parse(text);
        source.detachComments(Regions::isMarker);
        return source;
    }

    private void pair(List<Member> lefts, List<Member> rights) {
        Map<String, Member> byKey = new HashMap<>();
        for (Member r : rights) {
            if (r.kind == Kind.FIELD) {
                r.names.forEach(n -> byKey.putIfAbsent(r.classPath + "#" + n, r));
            } else {
                byKey.putIfAbsent(r.key(), r);
            }
        }
        Map<Member, Member> leftOf = new HashMap<>();
        Map<Member, Member> matched = new LinkedHashMap<>(); // left → right（なければ null）
        for (Member l : lefts) {
            Member r = null;
            if (l.kind == Kind.FIELD) {
                for (String n : l.names) {
                    Member candidate = byKey.get(l.classPath + "#" + n);
                    if (candidate != null && candidate.kind == Kind.FIELD && !leftOf.containsKey(candidate)) {
                        r = candidate;
                        break;
                    }
                }
            } else {
                Member candidate = byKey.get(l.key());
                if (candidate != null && candidate.kind != Kind.FIELD && !leftOf.containsKey(candidate)) {
                    r = candidate;
                }
            }
            if (r != null) {
                leftOf.put(r, l);
            }
            matched.put(l, r);
        }
        // right に出てくる順。left にしかないものは、left で直前にあるメンバーの組の後ろ
        Map<Member, MemberPair> pairOfRight = new HashMap<>();
        for (Member r : rights) {
            MemberPair p = new MemberPair(this, leftOf.get(r), r);
            pairOfRight.put(r, p);
            pairs.add(p);
        }
        MemberPair previous = null;
        for (Map.Entry<Member, Member> e : matched.entrySet()) {
            if (e.getValue() != null) {
                previous = pairOfRight.get(e.getValue());
            } else {
                MemberPair p = new MemberPair(this, e.getKey(), null);
                pairs.add(previous == null ? 0 : pairs.indexOf(previous) + 1, p);
                previous = p;
            }
        }
    }

    /** 名前のあるクラス（インターフェース、enum、record）と、その行の範囲。 */
    private static Map<String, int[]> classes(JavaSource source) {
        Map<String, int[]> result = new HashMap<>();
        List<Class<? extends ParserRuleContext>> kinds = Compat.listOf(JavaParser.ClassDeclarationContext.class,
                JavaParser.InterfaceDeclarationContext.class, JavaParser.EnumDeclarationContext.class,
                JavaParser.RecordDeclarationContext.class);
        for (Class<? extends ParserRuleContext> kind : kinds) {
            for (Node n : source.findAll(kind)) {
                List<String> names = new ArrayList<>();
                boolean local = false;
                for (ParserRuleContext p = n.context(); p != null; p = p.getParent()) {
                    ParserRuleContext current = p;
                    if (kinds.stream().anyMatch(c -> c.isInstance(current))) {
                        names.add(0, p.getRuleContext(JavaParser.IdentifierContext.class, 0).getText());
                    } else if (p instanceof JavaParser.BlockContext || (p instanceof JavaParser.ClassBodyContext
                            && !(p.getParent() instanceof JavaParser.ClassDeclarationContext))) {
                        local = true;
                    }
                }
                if (!local) {
                    result.putIfAbsent(String.join(".", names),
                            new int[] {n.context().getStart().getLine(), n.context().getStop().getLine()});
                }
            }
        }
        return result;
    }

    /** 組の一覧。right に出てくる順。left にしかないものは、left で直前にあるメンバーの組の後ろ。 */
    public List<MemberPair> pairs() {
        return Compat.copyOf(pairs);
    }

    /** right の禁止領域（開始行の順）。 */
    public List<Region> regions() {
        return Compat.copyOf(rightRegions.regions);
    }

    /** left の禁止領域。left を採用したメンバーの中にあるものは、そのまま結果に入る。 */
    public List<Region> leftRegions() {
        return Compat.copyOf(leftRegions.regions);
    }

    /** right で、対になる相手がなかった印。領域としては扱わない。 */
    public List<Marker> unmatchedMarkers() {
        return Compat.copyOf(rightRegions.unmatched);
    }

    public List<Marker> leftUnmatchedMarkers() {
        return Compat.copyOf(leftRegions.unmatched);
    }

    /** 呼ばれた操作を反映した、right を土台にした結果。操作がなければ right と同じ文字列。 */
    public String result() {
        JavaSource target = parse(rightText);
        // 足す位置が禁止領域の中になるときは、領域の終わりの後ろへ。
        // ただし、足す先のクラスをまるごと含む領域は対象にしない（後ろへずらすとクラスの外に出てしまう）
        target.shiftInsertions(line -> {
            int[] cls = null; // その行を含む、いちばん内側のクラス
            for (int[] range : rightClasses.values()) {
                if (range[0] <= line && line <= range[1] && (cls == null || range[1] - range[0] < cls[1] - cls[0])) {
                    cls = range;
                }
            }
            for (Region r : rightRegions.regions) {
                if (r.startLine() <= line && line < r.endLine() && (cls == null || r.endLine() <= cls[1])) {
                    return r.endLine();
                }
            }
            return line;
        });
        List<Member> members = Member.collect(target);
        List<MemberPair> addedWithMarkers = new ArrayList<>();
        for (MemberPair p : pairs) {
            if (p.action == MemberPair.Action.NONE) {
                continue;
            }
            boolean drop = p.action == MemberPair.Action.DROP;
            String comment = drop ? null : p.comment();
            if (p.right == null) {
                Member from = comment == null ? p.left : withComment(p.left, comment);
                if (from.method != null) {
                    target.copy(from.method, p.left.classPath);
                } else {
                    target.copy(from.field, p.left.classPath);
                }
                if (!p.before.isEmpty()) {
                    addedWithMarkers.add(p);
                }
                continue;
            }
            Member m = members.get(p.right.ordinal);
            if (p.action == MemberPair.Action.KEEP_RIGHT) {
                if (comment != null) { // メンバーの記述はそのまま、上にコメントだけ足す
                    String kept = comment + "\n" + m.declaration.text();
                    if (m.method != null) {
                        apply(m.method, false, kept);
                    } else {
                        apply(m.field, false, kept);
                    }
                }
                continue;
            }
            String text = wrap(p, comment == null ? p.newText : comment + "\n" + p.newText);
            if (m.method != null) {
                apply(m.method, drop, text);
            } else {
                apply(m.field, drop, text);
            }
        }
        if (addedWithMarkers.isEmpty()) {
            return target.text();
        }
        // 追加したメンバーの前後にマーカーを書く（追加した結果を読み直して、そのメンバーを置き換える）
        JavaSource second = parse(target.text());
        List<Member> added = Member.collect(second);
        for (MemberPair p : addedWithMarkers) {
            for (Member m : added) {
                if (m.key().equals(p.left.key())) {
                    String text = wrap(p, m.declaration.text());
                    if (m.method != null) {
                        apply(m.method, false, text);
                    } else {
                        apply(m.field, false, text);
                    }
                    break;
                }
            }
        }
        return second.text();
    }

    /** left のメンバーを外から囲んでいた領域のマーカーを、前後に付ける。 */
    private static String wrap(MemberPair p, String text) {
        List<String> lines = new ArrayList<>(p.before);
        lines.add(text);
        lines.addAll(p.after);
        return String.join("\n", lines);
    }

    /** left のメンバーの上にコメントを足したものを返す（left の写しを作って、そこから取る）。 */
    private Member withComment(Member member, String comment) {
        List<String> lines = new ArrayList<>(java.util.Arrays.asList(left.text().split("\n", -1)));
        int at = member.declaration.firstLine() - 1;
        String end = lines.get(at).endsWith("\r") ? "\r" : "";
        List<String> added = new ArrayList<>();
        for (String line : comment.split("\n", -1)) {
            added.add(member.declaration.indent() + line + end);
        }
        lines.addAll(at, added);
        return Member.collect(parse(String.join("\n", lines))).get(member.ordinal);
    }

    private static void apply(MethodEdit m, boolean drop, String text) {
        if (drop) {
            m.removeDeclaration();
        } else {
            m.replaceDeclaration(text);
        }
    }

    private static void apply(FieldEdit f, boolean drop, String text) {
        if (drop) {
            f.removeDeclaration();
        } else {
            f.replaceDeclaration(text);
        }
    }

    /** 組ごとの状態と、行った操作・その結果の一覧。 */
    public String report() {
        int width = pairs.stream().mapToInt(p -> p.key().length()).max().orElse(1);
        StringBuilder sb = new StringBuilder();
        for (MemberPair p : pairs) {
            sb.append(String.format("%-" + width + "s  %-10s  ", p.key(), p.status()));
            if (p.action == MemberPair.Action.NONE) {
                sb.append("（操作なし）");
            } else {
                sb.append(p.action == MemberPair.Action.DROP ? "drop" : p.action == MemberPair.Action.KEEP_RIGHT ? "takeRight" : "takeLeft");
                if (!p.notes().isEmpty()) {
                    sb.append("  ").append(String.join("; ", p.notes()));
                }
                if (p.action != MemberPair.Action.DROP && p.comment() != null) {
                    sb.append("  コメント: ").append(p.comment().replace("\n", " / "));
                }
            }
            sb.append('\n');
        }
        for (Marker m : rightRegions.unmatched) {
            sb.append("対にならないマーカー: ").append(options.rightName).append(':').append(m.line()).append(' ')
                    .append(m.kind()).append(m.start() ? "開始" : "終了").append(" <").append(m.id()).append(">\n");
        }
        return sb.toString();
    }
}
