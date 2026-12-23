package jmerge.diff;

import jedit.Compat;
import java.util.ArrayList;
import java.util.List;

import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;

import jmerge.region.Marker;
import jmerge.region.Region;
import jmerge.region.Regions;

/** left と right で一致したメンバーの組（片方にしかないものも 1 つの組）。 */
public final class MemberPair {
    enum Action { NONE, TAKE_LEFT, DROP, KEEP_RIGHT }

    private final MemberDiff diff;
    /** 内部用。left 側のメンバー。なければ null。 */
    public final Member left;
    /** 内部用。right 側のメンバー。なければ null。 */
    public final Member right;
    private final Status status;
    private final List<String> leftLines; // right の字下げの単位に合わせた left の行
    private Patch<String> patch;

    Action action = Action.NONE;
    String newText; // TAKE_LEFT で置き換える記述。追加するとき（LEFT_ONLY）は null
    List<String> before = Compat.listOf(); // TAKE_LEFT で、メンバーの前に書く開始マーカー（外側から順）
    List<String> after = Compat.listOf(); // TAKE_LEFT で、メンバーの後ろに書く終了マーカー（内側から順）
    private List<String> notes = Compat.listOf();
    private String comment; // left を採ったときに、メンバーの上に書くコメント（なければ null）

    MemberPair(MemberDiff diff, Member left, Member right) {
        this.diff = diff;
        this.left = left;
        this.right = right;
        if (left != null && right != null) {
            this.leftLines = Lines.convertIndent(left.lines, left.declaration.indentUnit(),
                    right.declaration.indentUnit());
            this.status = Member.tokens(left.declaration.text()).equals(Member.tokens(right.declaration.text()))
                    ? Status.SAME : Status.CHANGED;
        } else {
            this.leftLines = left == null ? Compat.listOf() : left.lines;
            this.status = left == null ? Status.RIGHT_ONLY : Status.LEFT_ONLY;
        }
    }

    public Status status() {
        return status;
    }

    public Kind kind() {
        return one().kind;
    }

    /** 囲んでいるクラス。入れ子は Outer.Inner。 */
    public String className() {
        return one().classPath;
    }

    /** メソッド名、コンストラクタならクラス名、フィールドなら最初の名前。 */
    public String name() {
        return one().name;
    }

    /** 組を見分ける文字列。Foo#calc(int,String)、Foo#&lt;init&gt;(int)、Foo#total。 */
    public String key() {
        return one().key();
    }

    /** left 側の編集対象（jedit の MethodEdit か FieldEdit）。なければ null。 */
    public Object left() {
        return left == null ? null : left.method != null ? left.method : left.field;
    }

    /** right 側の編集対象。なければ null。 */
    public Object right() {
        return right == null ? null : right.method != null ? right.method : right.field;
    }

    /** left の記述（直前に続くコメントから末尾まで。字下げは取り除いてある）。なければ null。 */
    public String leftText() {
        return left == null ? null : String.join("\n", left.lines);
    }

    public String rightText() {
        return right == null ? null : String.join("\n", right.lines);
    }

    /** left のファイルでの開始行。なければ 0。 */
    public int leftLine() {
        return left == null ? 0 : left.declaration.firstLine();
    }

    public int rightLine() {
        return right == null ? 0 : right.declaration.firstLine();
    }

    /** 記述が、空白やコメントまで同じか（字下げの深さと単位、行末の空白の違いは除く）。 */
    public boolean sameText() {
        return left != null && right != null && leftLines.equals(right.lines);
    }

    /** left から right への行の差分。片方にしかなければ空。 */
    public List<AbstractDelta<String>> deltas() {
        return left == null || right == null ? Compat.listOf() : Lines.deltas(patch());
    }

    /** unified diff。違いのない組、片方にしかない組では空文字列。 */
    public String unifiedDiff() {
        if (status != Status.CHANGED) {
            return "";
        }
        List<String> out = UnifiedDiffUtils.generateUnifiedDiff(diff.options.leftName + ":" + leftLine(),
                diff.options.rightName + ":" + rightLine(), leftLines, patch(), diff.options.context);
        return String.join("\n", out) + "\n";
    }

    private Patch<String> patch() {
        if (patch == null) {
            patch = Lines.diff(leftLines, right.lines, diff.options);
        }
        return patch;
    }

    /** 内部用。right の字下げの単位に合わせた left の行。left がなければ空。中身を変更しないこと。 */
    public List<String> leftLines() {
        return leftLines;
    }

    /** このメンバーの right 側にある禁止領域。left を採用すると、メンバーの中にあるものは結果に入らない。 */
    public List<Region> regions() {
        return right == null ? Compat.listOf() : overlapping(diff.rightRegions.regions, right);
    }

    /** このメンバーの left 側にある禁止領域。left を採用すると、left の記述の一部としてそのまま結果に入る。 */
    public List<Region> leftRegions() {
        return left == null ? Compat.listOf() : overlapping(diff.leftRegions.regions, left);
    }

    private static List<Region> overlapping(List<Region> regions, Member m) {
        List<Region> result = new ArrayList<>();
        for (Region r : regions) {
            if (r.startLine() <= m.declaration.lastLine() && r.endLine() >= m.declaration.firstLine()) {
                result.add(r);
            }
        }
        return result;
    }

    /**
     * left の定義を採用する。right のメンバーを left の記述でまるごと置き換える（right になければ追加する）。
     * left の禁止領域は、left の記述の一部としてそのまま結果に入る。
     * left のメンバーを外から囲んでいる領域は、そのマーカーをメンバーの前後に書く
     * （right で、同じ種類・番号の領域が既に囲んでいるときは書かない）。
     * right のメンバーの中にあった禁止領域は結果に入らない（何が入らなかったかは notes() でわかる）。
     *
     * @throws IllegalStateException left にないメンバー（RIGHT_ONLY）のとき
     * @throws IllegalArgumentException right に、追加先のクラスがないとき
     */
    public void takeLeft() {
        if (left == null) {
            throw new IllegalStateException("nothing to take: " + key() + " is not in the left source");
        }
        if (right == null && diff.rightClasses.get(left.classPath) == null) {
            throw new IllegalArgumentException("the right source has no class " + left.classPath + " to add "
                    + key() + " to");
        }
        action = Action.TAKE_LEFT;
        List<String> list = new ArrayList<>();
        if (right != null) {
            list.addAll(lost(right, regions(), "は採用しなかった"));
        }
        // left のメンバーを外から囲む領域のマーカーは、メンバーの記述に入っていないので、ここで前後に付ける
        before = new ArrayList<>();
        after = new ArrayList<>();
        List<Integer> inside = markerLines(left);
        for (Region r : leftRegions()) {
            if (inside.contains(r.startLine()) && inside.contains(r.endLine())) {
                continue; // メンバーの中にある。left の記述と一緒に入る
            }
            boolean around = r.startLine() < left.declaration.firstLine() && r.endLine() > left.declaration.lastLine();
            if (!around) {
                list.add("left の " + describe(r) + " のマーカーの片方がメンバーの外にあるので、結果に入っていない");
                continue;
            }
            if (!aroundOnRight(r)) {
                before.add("// " + r.kind() + "開始 <" + r.id() + ">");
                after.add(0, "// " + r.kind() + "終了 <" + r.id() + ">");
                list.add("left の " + describe(r) + " のマーカーも結果に入れた");
            }
        }
        newText = right == null ? null : String.join("\n", leftLines);
        notes = list;
    }

    /**
     * left の定義を採用し、そのメンバーの前（上の行）にコメントを書く。takeLeft() のあとに comment(text) を呼ぶのと同じ。
     *
     * @throws IllegalArgumentException コメントとして読めないとき（このとき left も採用しない）
     */
    public void takeLeftBeforeComment(String text) {
        comment(text); // 先に確かめる
        takeLeft();
    }

    /**
     * right の定義をそのまま残し、そのメンバーの前（上の行）にコメントを書く。メンバーの記述は変えない。
     *
     * @throws IllegalStateException right にないメンバー（LEFT_ONLY）のとき
     * @throws IllegalArgumentException コメントとして読めないとき
     */
    public void takeRightBeforeComment(String text) {
        if (right == null) {
            throw new IllegalStateException("nothing to keep: " + key() + " is not in the right source");
        }
        comment(text); // 先に確かめる
        action = Action.KEEP_RIGHT;
        notes = Compat.listOf();
    }

    /** right から削除する。メンバーの中に禁止領域があっても、一緒に削除する（notes() でわかる）。 */
    public void drop() {
        if (right == null) {
            throw new IllegalStateException("nothing to drop: " + key() + " is not in the right source");
        }
        action = Action.DROP;
        notes = lost(right, regions(), "ごと削除した");
    }

    /**
     * left を採ったとき（または takeRightBeforeComment で right を残したとき）に、結果のメンバーの上
     * （そのメンバーに付いているコメントよりも上）に書くコメントを決める。
     * takeLeft() の前でも後でも呼べる。それ以外の場合（drop、操作なし）は書かれない。
     * 行ごとに、// で始まっていなければ頭に // を付ける。全体が ブロックコメント（/* ... *&#47;）ならそのまま使う。
     * null か空の文字列なら、コメントを付けない。
     *
     * @throws IllegalArgumentException コメントとして読めないとき（コードが混ざっている、閉じていない）
     */
    public MemberPair comment(String text) {
        if (text == null || Compat.isBlank(text)) {
            comment = null;
            return this;
        }
        String normalized;
        if (Compat.strip(text).startsWith("/*")) {
            normalized = String.join("\n", Compat.lines(Compat.strip(text)).collect(java.util.stream.Collectors.toList()));
        } else {
            List<String> lines = new ArrayList<>();
            for (String line : text.split("\\R", -1)) {
                String t = Compat.strip(line);
                lines.add(t.startsWith("//") ? t : Compat.stripTrailing("// " + t));
            }
            normalized = String.join("\n", lines);
        }
        jedit.parser.JavaLexer lexer = new jedit.parser.JavaLexer(org.antlr.v4.runtime.CharStreams.fromString(normalized + "\n"));
        lexer.removeErrorListeners();
        boolean[] bad = new boolean[1];
        lexer.addErrorListener(new org.antlr.v4.runtime.BaseErrorListener() {
            @Override
            public void syntaxError(org.antlr.v4.runtime.Recognizer<?, ?> recognizer, Object symbol, int line, int column,
                    String message, org.antlr.v4.runtime.RecognitionException e) {
                bad[0] = true;
            }
        });
        for (org.antlr.v4.runtime.Token t : lexer.getAllTokens()) {
            if (t.getChannel() == org.antlr.v4.runtime.Token.DEFAULT_CHANNEL) {
                bad[0] = true;
            }
        }
        if (bad[0]) {
            throw new IllegalArgumentException("not a comment: " + text);
        }
        comment = normalized;
        return this;
    }

    /** comment(text) で決めたコメント（// を付けたあとの形）。なければ null。 */
    public String comment() {
        return comment;
    }

    /** takeLeft() / drop() / takeRightBeforeComment() を取り消して、right のままにする。 */
    public void keepRight() {
        action = Action.NONE;
        notes = Compat.listOf();
    }

    /** takeLeft() を呼んだら、このメンバーの記述がどうなるか（呼ばずに確かめる）。left の記述を、right のインデントに合わせたもの。 */
    public String preview() {
        if (left == null) {
            throw new IllegalStateException("nothing to take: " + key() + " is not in the left source");
        }
        return String.join("\n", leftLines);
    }

    /** 最後に呼んだ操作の説明（結果に入らなかった right の禁止領域など）。 */
    public List<String> notes() {
        return notes;
    }

    private Member one() {
        return right != null ? right : left;
    }

    /** 領域の中身（印の行を除く）を 1 行にしたもの。 */
    private static String inside(Region r) {
        List<String> lines = r.lines();
        return String.join(" / ", lines.subList(1, lines.size() - 1).stream().map(Compat::strip).collect(java.util.stream.Collectors.toList()));
    }

    private static String describe(Region r) {
        return r.kind() + " <" + r.id() + ">";
    }

    /** right で、同じ種類・番号の領域が、既にこのメンバー（追加するときは追加先のクラス）を囲んでいるか。 */
    private boolean aroundOnRight(Region leftRegion) {
        int first;
        int last;
        if (right != null) {
            first = right.declaration.firstLine();
            last = right.declaration.lastLine();
        } else {
            int[] range = diff.rightClasses.get(left.classPath);
            first = range[0];
            last = range[1];
        }
        for (Region r : diff.rightRegions.regions) {
            if (r.kind() == leftRegion.kind() && r.id().equals(leftRegion.id()) && r.startLine() < first && r.endLine() > last) {
                return true;
            }
        }
        return false;
    }

    /** メンバーの記述の中にあるマーカーの行番号。 */
    private static List<Integer> markerLines(Member m) {
        Regions inside = Regions.parse(m.lines, m.declaration.firstLine());
        List<Integer> lines = new ArrayList<>();
        for (Region r : inside.regions) {
            lines.add(r.startLine());
            lines.add(r.endLine());
        }
        for (Marker marker : inside.unmatched) {
            lines.add(marker.line());
        }
        return lines;
    }

    /** メンバーを置き換える（または削除する）と結果からなくなる right の禁止領域の説明。 */
    private static List<String> lost(Member m, List<Region> regions, String what) {
        List<Integer> inside = markerLines(m);
        List<Region> touched = new ArrayList<>();
        for (Region r : regions) {
            if (inside.contains(r.startLine()) || inside.contains(r.endLine())) {
                touched.add(r); // メンバーをまるごと含む領域は、マーカーが外にあるので何も失わない
            }
        }
        List<String> result = new ArrayList<>();
        for (Region r : Regions.outermost(touched)) {
            if (inside.contains(r.startLine()) && inside.contains(r.endLine())) {
                result.add("right の " + describe(r) + " " + what + ": " + inside(r));
            } else {
                result.add("right の " + describe(r) + " のマーカーの片方がなくなった");
            }
        }
        return result;
    }
}
