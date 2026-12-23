package jmerge.diff;

import jedit.Compat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.github.difflib.DiffUtils;
import com.github.difflib.algorithm.myers.MyersDiff;
import com.github.difflib.algorithm.myers.MyersDiffWithLinearSpace;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;

import jmerge.Options;

/** 内部用。行の並びの扱い。差分は java-diff-utils で取る。 */
public final class Lines {
    private Lines() {
    }

    /** 内部用。from から to への行の差分。取り方は options.algorithm。 */
    public static Patch<String> diff(List<String> from, List<String> to, Options options) {
        return options.algorithm == Options.Algorithm.MYERS
                ? DiffUtils.diff(from, to, new MyersDiff<String>())
                : DiffUtils.diff(from, to, new MyersDiffWithLinearSpace<String>());
    }

    /** 内部用。差分ブロックを、元の側の行の順に並べたもの。 */
    public static List<AbstractDelta<String>> deltas(Patch<String> patch) {
        List<AbstractDelta<String>> list = new ArrayList<>(patch.getDeltas());
        list.sort(Comparator.comparingInt(d -> d.getSource().getPosition()));
        return list;
    }

    /** 内部用。from の各行が to の何行目に対応するか。対応する行がなければ -1。 */
    public static int[] mapping(List<String> from, List<String> to, Options options) {
        int[] map = new int[from.size()];
        Arrays.fill(map, -1);
        int f = 0;
        int t = 0;
        for (AbstractDelta<String> d : deltas(diff(from, to, options))) {
            for (; f < d.getSource().getPosition(); f++, t++) {
                map[f] = t;
            }
            f = d.getSource().getPosition() + d.getSource().size();
            t = d.getTarget().getPosition() + d.getTarget().size();
        }
        for (; f < from.size(); f++, t++) {
            map[f] = t;
        }
        return map;
    }

    /** 宣言の記述を行に分け、行末の空白を取り除く。 */
    static List<String> of(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            lines.add(Compat.stripTrailing(line));
        }
        return lines;
    }

    /** 内部用。行頭の字下げの単位を入れ替える（タブ → 空白 4 つ、など）。 */
    public static List<String> convertIndent(List<String> lines, String fromUnit, String toUnit) {
        if (fromUnit.equals(toUnit) || fromUnit.isEmpty()) {
            return lines;
        }
        List<String> result = new ArrayList<>();
        for (String line : lines) {
            int n = 0;
            while (line.startsWith(fromUnit, n * fromUnit.length())) {
                n++;
            }
            result.add(Compat.repeat(toUnit, n) + line.substring(n * fromUnit.length()));
        }
        return result;
    }
}
