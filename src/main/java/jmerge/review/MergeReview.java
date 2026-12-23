package jmerge.review;

import jedit.Compat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.github.difflib.patch.AbstractDelta;

import jedit.JavaSource;
import jmerge.Options;
import jmerge.diff.Kind;
import jmerge.diff.Lines;
import jmerge.diff.Member;
import jmerge.diff.MemberDiff;
import jmerge.diff.MemberPair;
import jmerge.diff.Status;

/**
 * 手動でマージした結果が、left と right のどちらを選んだかを調べる。
 * left と right で違いのあるメンバーごとに、差分の差分ブロック 1 つずつを判定する。
 * 行がそのまま一致すればその側。一致しなければ TF-IDF の類似度で決める。
 */
public final class MergeReview {
    private final List<MemberReview> members = new ArrayList<>();
    private final List<String> missing = new ArrayList<>();

    private MergeReview(JavaSource left, JavaSource right, JavaSource merged, Options options, Similarity given) {
        MemberDiff diff = MemberDiff.of(left, right, options);
        Similarity similarity = given != null ? given : Similarity.tfidf(left, right, options);
        Map<String, Member> inMerged = new HashMap<>();
        for (Member m : Member.collect(MemberDiff.parse(merged.text()))) {
            if (m.kind == Kind.FIELD) {
                m.names.forEach(n -> inMerged.putIfAbsent("field " + m.classPath + "#" + n, m));
            } else {
                inMerged.putIfAbsent(m.key(), m);
            }
        }
        for (MemberPair p : diff.pairs()) {
            if (p.status() != Status.CHANGED) {
                continue;
            }
            Member m = find(inMerged, p);
            if (m == null) {
                missing.add(p.key());
            } else {
                members.add(new MemberReview(p.key(), p.leftLine(), p.rightLine(), m.declaration.firstLine(),
                        hunks(p, m, similarity, options)));
            }
        }
    }

    public static MergeReview of(JavaSource left, JavaSource right, JavaSource merged) {
        return new MergeReview(left, right, merged, Options.defaults(), null);
    }

    public static MergeReview of(JavaSource left, JavaSource right, JavaSource merged, Options options) {
        return new MergeReview(left, right, merged, options, null);
    }

    /** 類似度の計算に、渡した Similarity を使う（語の重みを、複数のファイルから計算したいとき）。 */
    public static MergeReview of(JavaSource left, JavaSource right, JavaSource merged, Options options,
                                 Similarity similarity) {
        return new MergeReview(left, right, merged, options, similarity);
    }

    /** left と right で違いがあり、マージした結果にもあるメンバー。right に出てくる順。 */
    public List<MemberReview> members() {
        return Compat.copyOf(members);
    }

    /** left と right で違いがあるが、マージした結果にないメンバー。 */
    public List<String> missingInMerged() {
        return Compat.copyOf(missing);
    }

    private static Member find(Map<String, Member> inMerged, MemberPair p) {
        if (p.right.kind != Kind.FIELD) {
            return inMerged.get(p.right.key());
        }
        List<String> names = new ArrayList<>(p.right.names);
        names.addAll(p.left.names);
        for (String n : names) {
            Member m = inMerged.get("field " + p.right.classPath + "#" + n);
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    private static List<HunkChoice> hunks(MemberPair p, Member mergedMember, Similarity similarity, Options options) {
        List<String> left = p.leftLines();
        List<String> right = p.right.lines;
        List<String> merged = Lines.convertIndent(mergedMember.lines, mergedMember.declaration.indentUnit(),
                p.right.declaration.indentUnit());
        List<AbstractDelta<String>> deltas = Lines.deltas(Lines.diff(left, right, options));

        // left と right で同じ行（差分ブロックの間の行）と、差分ブロックごとの「直前の同じ行」の番号
        List<String> common = new ArrayList<>();
        List<int[]> commonAt = new ArrayList<>(); // left の位置、right の位置
        int[] before = new int[deltas.size()];
        int l = 0;
        int r = 0;
        for (int i = 0; i < deltas.size(); i++) {
            AbstractDelta<String> d = deltas.get(i);
            for (; l < d.getSource().getPosition(); l++, r++) {
                common.add(left.get(l));
                commonAt.add(new int[] {l, r});
            }
            before[i] = common.size() - 1;
            l = d.getSource().getPosition() + d.getSource().size();
            r = d.getTarget().getPosition() + d.getTarget().size();
        }
        for (; l < left.size(); l++, r++) {
            common.add(left.get(l));
            commonAt.add(new int[] {l, r});
        }
        int[] inMerged = Lines.mapping(common, merged, options);

        List<HunkChoice> result = new ArrayList<>();
        for (int i = 0; i < deltas.size(); i++) {
            AbstractDelta<String> d = deltas.get(i);
            // 差分ブロックの前後の同じ行を、マージした結果の中で探す。なければ外側へ広げる
            int j = before[i];
            while (j >= 0 && inMerged[j] < 0) {
                j--;
            }
            int k = before[i] + 1;
            while (k < common.size() && inMerged[k] < 0) {
                k++;
            }
            boolean widened = j != before[i] || k != before[i] + 1;
            int start = j >= 0 ? inMerged[j] + 1 : 0;
            int end = k < common.size() ? inMerged[k] : merged.size();
            List<String> mergedLines = Compat.copyOf(merged.subList(start, end));
            List<String> leftLines = Compat.copyOf(d.getSource().getLines());
            List<String> rightLines = Compat.copyOf(d.getTarget().getLines());
            List<String> leftSpan = leftLines;
            List<String> rightSpan = rightLines;
            if (widened) {
                leftSpan = left.subList(j >= 0 ? commonAt.get(j)[0] + 1 : 0,
                        k < common.size() ? commonAt.get(k)[0] : left.size());
                rightSpan = right.subList(j >= 0 ? commonAt.get(j)[1] + 1 : 0,
                        k < common.size() ? commonAt.get(k)[1] : right.size());
            }

            Choice exact = exact(strip(leftSpan), strip(rightSpan), strip(mergedLines));
            double leftScore = exact == Choice.LEFT ? 1.0 : similarity.score(mergedLines, leftSpan);
            double rightScore = exact == Choice.RIGHT ? 1.0 : similarity.score(mergedLines, rightSpan);
            Choice choice;
            if (exact != null) {
                choice = exact;
            } else if (leftScore < options.lowScore && rightScore < options.lowScore) {
                choice = Choice.NEITHER;
            } else if (Math.abs(leftScore - rightScore) < options.margin) {
                choice = Choice.UNCLEAR;
            } else {
                choice = leftScore > rightScore ? Choice.LEFT : Choice.RIGHT;
            }
            result.add(new HunkChoice(leftLines, rightLines, mergedLines,
                    p.leftLine() + d.getSource().getPosition(), p.rightLine() + d.getTarget().getPosition(),
                    mergedMember.declaration.firstLine() + start, exact, leftScore, rightScore, choice, widened));
        }
        return result;
    }

    private static List<String> strip(List<String> lines) {
        return lines.stream().map(Compat::strip).collect(java.util.stream.Collectors.toList());
    }

    private static Choice exact(List<String> left, List<String> right, List<String> merged) {
        if (merged.equals(left)) {
            return Choice.LEFT;
        }
        if (merged.equals(right)) {
            return Choice.RIGHT;
        }
        List<String> both = new ArrayList<>(left);
        both.addAll(right);
        List<String> reversed = new ArrayList<>(right);
        reversed.addAll(left);
        return merged.equals(both) || merged.equals(reversed) ? Choice.BOTH : null;
    }

    /** メンバーごと、差分ブロックごとの判定の一覧。 */
    public String report() {
        StringBuilder sb = new StringBuilder();
        for (MemberReview m : members) {
            sb.append(m.key()).append('\n');
            for (HunkChoice h : m.hunks()) {
                sb.append(String.format(Locale.ROOT, "  left:%d right:%d merged:%d  %-7s  ", h.leftLine(), h.rightLine(),
                        h.mergedLine(), h.choice()));
                if (h.exact() != null) {
                    sb.append("行が一致");
                } else {
                    sb.append(String.format(Locale.ROOT, "left=%.2f right=%.2f", h.leftScore(), h.rightScore()));
                }
                if (h.widened()) {
                    sb.append("  （範囲を広げて比較）");
                }
                sb.append('\n');
            }
        }
        for (String key : missing) {
            sb.append(key).append("  マージした結果にない\n");
        }
        return sb.toString();
    }
}
