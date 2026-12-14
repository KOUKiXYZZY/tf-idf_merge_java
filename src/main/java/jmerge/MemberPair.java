package jmerge;

import jedit.Compat;
import java.util.ArrayList;
import java.util.List;

import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;

/** left と right で一致したメンバーの組（片方にしかないものも 1 つの組）。 */
public final class MemberPair {
    enum Action { NONE, TAKE_LEFT, DROP }

    private final MemberDiff diff;
    final Member left;
    final Member right;
    private final Status status;
    private final List<String> leftLines; // right の字下げの単位に合わせた left の行
    private Patch<String> patch;

    Action action = Action.NONE;
    String newText; // TAKE_LEFT で置き換える記述。足すとき（LEFT_ONLY）は null
    private Outcome outcome;
    private boolean dropAsked;
    private List<String> notes = Compat.listOf();

    private static final class Plan {
        private final Outcome outcome;
        private final String text;
        private final List<String> notes;

        Plan(Outcome outcome, String text, List<String> notes) {
            this.outcome = outcome;
            this.text = text;
            this.notes = notes;
        }

        public Outcome outcome() {
            return outcome;
        }

        public String text() {
            return text;
        }

        public List<String> notes() {
            return notes;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Plan)) {
                return false;
            }
            Plan other = (Plan) o;
            return java.util.Objects.equals(outcome, other.outcome)
                    && java.util.Objects.equals(text, other.text)
                    && java.util.Objects.equals(notes, other.notes);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(outcome, text, notes);
        }

        @Override
        public String toString() {
            return "Plan[outcome=" + outcome + ", text=" + text + ", notes=" + notes + "]";
        }
    }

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

    List<String> leftLines() {
        return leftLines;
    }

    /** この組の right 側にかかっている禁止領域。 */
    public List<Region> regions() {
        return right == null ? Compat.listOf() : overlapping(diff.rightRegions.regions, right);
    }

    /** この組の left 側にかかっている禁止領域。left を採るときに必ず残し、right の領域とぶつかれば left を優先する。 */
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

    /** left の定義を採る。禁止領域の置き場所は、設定の規則（既定は RegionRule.DEFAULT）で決める。 */
    public Outcome takeLeft() {
        return takeLeft(diff.options.regionRule);
    }

    /** left の定義を採る。禁止領域の置き場所を rule で決める。 */
    public Outcome takeLeft(RegionRule rule) {
        Plan plan = plan(rule);
        outcome = plan.outcome();
        notes = plan.notes();
        dropAsked = false;
        if (outcome == Outcome.TAKEN || outcome == Outcome.MERGED) {
            action = Action.TAKE_LEFT;
            newText = plan.text();
        } else {
            action = Action.NONE;
        }
        return outcome;
    }

    /** right から消す。禁止領域がかかっていれば何もしない。 */
    public Outcome drop() {
        if (right == null) {
            throw new IllegalStateException("nothing to drop: " + key() + " is not in the right source");
        }
        List<Region> regions = regions();
        dropAsked = true;
        if (regions.isEmpty()) {
            action = Action.DROP;
            outcome = Outcome.TAKEN;
            notes = Compat.listOf();
        } else {
            action = Action.NONE;
            outcome = Outcome.PROTECTED;
            notes = Compat.listOf(describe(regions.get(0)) + " がかかっている");
        }
        return outcome;
    }

    /** takeLeft() / drop() を取り消して、right のままにする。 */
    public void keepRight() {
        action = Action.NONE;
        outcome = null;
        notes = Compat.listOf();
    }

    /**
     * takeLeft() を呼んだら、この組の記述がどうなるか（呼ばずに確かめる）。
     * 何もしないことになる場合（PROTECTED、CONFLICT）は null。
     */
    public String preview() {
        return preview(diff.options.regionRule);
    }

    public String preview(RegionRule rule) {
        Plan plan = plan(rule);
        if (plan.outcome() == Outcome.PROTECTED || plan.outcome() == Outcome.CONFLICT) {
            return null;
        }
        return plan.text() != null ? plan.text() : leftText();
    }

    /** 最後に呼んだ takeLeft() / drop() の結果。呼んでいなければ null。 */
    public Outcome outcome() {
        return outcome;
    }

    /** 最後に呼んだ操作が drop() だったか。 */
    boolean dropAsked() {
        return dropAsked;
    }

    /** 最後に呼んだ操作の説明（領域をどこに置いたか、採らなかった left の行、衝突の理由）。 */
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

    private Plan plan(RegionRule rule) {
        if (left == null) {
            throw new IllegalStateException("nothing to take: " + key() + " is not in the left source");
        }
        if (right == null) {
            int[] range = diff.rightClasses.get(left.classPath);
            if (range == null) {
                throw new IllegalArgumentException("the right source has no class " + left.classPath + " to add "
                        + key() + " to");
            }
            for (Region r : diff.rightRegions.regions) {
                if (r.startLine() < range[0] && r.endLine() > range[1]) {
                    if (!leftRegions().isEmpty()) {
                        return new Plan(Outcome.TAKEN, null, Compat.listOf(describe(r) + " がかかっているが、left に禁止領域があるので left を採った"));
                    }
                    return new Plan(Outcome.PROTECTED, null,
                            Compat.listOf("クラス " + left.classPath + " が " + describe(r) + " の中にある"));
                }
            }
            return new Plan(Outcome.TAKEN, null, Compat.listOf());
        }
        int first = right.declaration.firstLine();
        int last = right.declaration.lastLine();
        List<Region> inner = new ArrayList<>();
        List<String> through = new ArrayList<>();
        boolean leftHasRegions = !leftRegions().isEmpty();
        for (Region r : regions()) {
            if (r.startLine() < first && r.endLine() > last && leftHasRegions) {
                // メンバーをまるごと含む right の領域。left に領域があれば left を優先する
                through.add(describe(r) + " がかかっているが、left に禁止領域があるので left を採った");
            } else if (r.startLine() < first || r.endLine() > last) {
                return new Plan(Outcome.PROTECTED, null, Compat.listOf(describe(r) + " がメンバーの外まで続いている"));
            } else {
                inner.add(r);
            }
        }
        if (inner.isEmpty()) {
            return new Plan(Outcome.TAKEN, String.join("\n", leftLines), through);
        }
        return merge(Regions.outermost(inner), rule, first, through);
    }

    /**
     * right の禁止領域を残し、それ以外を left の内容にする。
     * left の禁止領域は必ず残す。right の領域が left の領域とぶつかるとき（同じ種類・番号、または同じ場所）は、
     * left を優先して right の領域を採らない。
     */
    private Plan merge(List<Region> regions, RegionRule rule, int firstLine, List<String> through) {
        List<String> rightLines = right.lines;
        // right から領域の行を抜き、抜いた位置を覚える
        List<String> rest = new ArrayList<>();
        int[] anchor = new int[regions.size()];
        int k = 0;
        for (int i = 0; i < rightLines.size(); i++) {
            if (k < regions.size() && i == regions.get(k).startLine() - firstLine) {
                anchor[k] = rest.size();
                i = regions.get(k).endLine() - firstLine;
                k++;
            } else {
                rest.add(rightLines.get(i));
            }
        }
        // left の領域。base の行ごとに、その行を含むいちばん外側の領域を覚える
        List<String> base = new ArrayList<>(leftLines);
        List<Region> allLeft = Regions.parse(base, 0).regions;
        List<Region> onLeft = Regions.outermost(allLeft);
        int[] owner = new int[base.size()];
        java.util.Arrays.fill(owner, -1);
        for (int i = 0; i < onLeft.size(); i++) {
            for (int line = onLeft.get(i).startLine(); line <= onLeft.get(i).endLine(); line++) {
                owner[line] = i;
            }
        }

        List<AbstractDelta<String>> deltas = Lines.deltas(Lines.diff(rest, base, diff.options));
        int[] at = new int[regions.size()];
        boolean[] dropped = new boolean[regions.size()];
        boolean[] removed = new boolean[base.size()];
        List<String> notes = new ArrayList<>(through);
        for (int r = 0; r < regions.size(); r++) {
            Region region = regions.get(r);
            if (allLeft.stream().anyMatch(l -> l.kind() == region.kind() && l.id().equals(region.id()))) {
                dropped[r] = true; // 同じ領域が left にある。left のものを使う
                notes.add(describe(region) + ": left の領域を採った。right の領域は採らなかった: " + inside(region));
                continue;
            }
            int a = anchor[r];
            AbstractDelta<String> touching = null;
            int shift = 0;
            for (AbstractDelta<String> d : deltas) {
                int s = d.getSource().getPosition();
                int z = d.getSource().size();
                if (z == 0 ? a == s : a >= s && a <= s + z) {
                    touching = d;
                    break;
                }
                if (s + z <= a) {
                    shift += d.getTarget().size() - z;
                }
            }
            int before;
            int after;
            Place place;
            if (touching == null) {
                before = after = a + shift;
                place = new Place(region, true, true, Compat.listOf());
            } else {
                int s = touching.getSource().getPosition();
                int z = touching.getSource().size();
                int t = touching.getTarget().getPosition();
                int w = touching.getTarget().size();
                if (z > 0 && a == s) {
                    before = after = t; // 直前の行は同じ。変わった行のかたまりの前
                    place = new Place(region, true, false, Compat.listOf());
                } else if (z > 0 && a == s + z) {
                    before = after = t + w; // 直後の行は同じ。変わった行のかたまりの後ろ
                    place = new Place(region, false, true, Compat.listOf());
                } else {
                    before = t;
                    after = t + w;
                    place = new Place(region, z == 0, z == 0, Compat.copyOf(touching.getTarget().getLines()));
                }
            }
            String where = describe(region);
            int clash = -1;
            for (int i = before; i < after && clash < 0; i++) {
                clash = owner[i];
            }
            if (clash < 0 && before == after && before > 0 && before < base.size() && owner[before] == owner[before - 1]) {
                clash = owner[before]; // 置き場所が left の領域の中
            }
            if (clash >= 0) {
                dropped[r] = true; // 同じ場所に left の領域がある。left を優先する
                notes.add(where + ": left の " + describe(onLeft.get(clash)) + " とぶつかるので採らなかった: " + inside(region));
                continue;
            }
            Placement placement = rule.decide(place);
            switch (placement) {
                case HERE:
                case BEFORE_LEFT_LINES:
                    at[r] = before;
                    break;
                case AFTER_LEFT_LINES:
                    at[r] = after;
                    break;
                case REPLACE_LEFT_LINES:
                    at[r] = before;
                    for (int i = before; i < after; i++) {
                        removed[i] = true;
                    }
                    if (after > before) {
                        notes.add(where + ": left の " + (after - before) + " 行を採らなかった: "
                                + String.join(" / ", base.subList(before, after).stream().map(Compat::strip).collect(java.util.stream.Collectors.toList())));
                    }
                    break;
                case DROP_REGION:
                    dropped[r] = true;
                    notes.add(where + ": 領域を捨てた");
                    break;
                default: {
                    String reason = !place.anchoredBefore() && !place.anchoredAfter()
                            ? "前後の行がどちらも変更されている"
                            : "その位置に left だけの行がある";
                    return new Plan(Outcome.CONFLICT, null, Compat.listOf(where + ": " + reason));
                }
            }
            if (!dropped[r] && !(placement == Placement.REPLACE_LEFT_LINES && after > before)) {
                notes.add(where + " を残した");
            }
        }

        List<String> out = new ArrayList<>();
        for (int i = 0; i <= base.size(); i++) {
            for (int r = 0; r < regions.size(); r++) {
                if (!dropped[r] && at[r] == i) {
                    Region region = regions.get(r);
                    out.addAll(rightLines.subList(region.startLine() - firstLine, region.endLine() - firstLine + 1));
                }
            }
            if (i < base.size() && !removed[i]) {
                out.add(base.get(i));
            }
        }
        return new Plan(Outcome.MERGED, String.join("\n", out), notes);
    }
}
