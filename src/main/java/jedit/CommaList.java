package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaLexer;

/**
 * 括弧で囲まれたカンマ区切りのリスト（仮引数・実引数）への追加と削除。
 * 位置はすべて書き換え前の並びを基準にする。操作は記録だけして、apply でまとめて流す。
 */
final class CommaList {
    private final CommonTokenStream tokens;
    private final int open;
    private final int[] starts;
    private final int[] stops;
    private final boolean[] removed;
    private final List<List<String>> inserts = new ArrayList<>();

    CommaList(CommonTokenStream tokens, int openParenIndex, List<? extends ParserRuleContext> elements) {
        this.tokens = tokens;
        this.open = openParenIndex;
        int n = elements.size();
        starts = new int[n];
        stops = new int[n];
        removed = new boolean[n];
        for (int i = 0; i < n; i++) {
            starts[i] = elements.get(i).getStart().getTokenIndex();
            stops[i] = elements.get(i).getStop().getTokenIndex();
        }
        for (int i = 0; i <= n; i++) {
            inserts.add(new ArrayList<>());
        }
    }

    int size() {
        return starts.length;
    }

    void add(int index, String code) {
        if (index < 0 || index > size()) {
            throw new IndexOutOfBoundsException("index " + index + " (size " + size() + ")");
        }
        String trimmed = Compat.strip(code);
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("empty code");
        }
        inserts.get(index).add(trimmed);
    }

    void remove(int index) {
        if (index < 0 || index >= size()) {
            throw new IndexOutOfBoundsException("index " + index + " (size " + size() + ")");
        }
        removed[index] = true;
    }

    /** 記録した操作を流す。何か操作があれば true。 */
    boolean apply(Rewriter rw) {
        int n = size();
        boolean changed = false;

        int firstKept = -1;
        for (int i = 0; i < n; i++) {
            if (!removed[i]) {
                firstKept = i;
                break;
            }
        }

        // 削除
        if (n > 0 && firstKept == -1) {
            rw.delete(starts[0], stops[n - 1]);
            changed = true;
        } else {
            if (firstKept > 0) {
                rw.delete(starts[0], starts[firstKept] - 1);
                changed = true;
            }
            for (int i = firstKept + 1; i < n; i++) {
                if (removed[i]) {
                    rw.delete(commaBefore(i), stops[i]);
                    changed = true;
                }
            }
        }

        // 追加: 前後の残る要素が同じものは 1 つにまとめる
        String sep = separator();
        int p = 0;
        while (p <= n) {
            int prev = lastKeptBefore(p);
            List<String> group = new ArrayList<>();
            int q = p;
            while (q <= n && lastKeptBefore(q) == prev) {
                group.addAll(inserts.get(q));
                q++;
            }
            if (!group.isEmpty()) {
                changed = true;
                if (prev >= 0) {
                    rw.insertAfter(stops[prev], sep + String.join(sep, group));
                } else if (firstKept >= 0) {
                    rw.insertBefore(starts[firstKept], String.join(sep, group) + sep);
                } else {
                    rw.insertAfter(open, String.join(", ", group));
                }
            }
            p = q;
        }
        return changed;
    }

    private int lastKeptBefore(int position) {
        for (int i = Math.min(position, size()) - 1; i >= 0; i--) {
            if (!removed[i]) {
                return i;
            }
        }
        return -1;
    }

    /** 要素 i の直前にあるカンマのトークン位置。 */
    private int commaBefore(int i) {
        for (int t = stops[i - 1] + 1; t < starts[i]; t++) {
            if (tokens.get(t).getType() == JavaLexer.COMMA) {
                return t;
            }
        }
        throw new IllegalStateException("comma not found before element " + i);
    }

    /** 既存の区切りの書き方（カンマ＋直後の空白）。手本がなければ ", "。 */
    private String separator() {
        if (size() < 2) {
            return ", ";
        }
        StringBuilder sb = new StringBuilder(",");
        for (int t = commaBefore(1) + 1; t < starts[1]; t++) {
            int type = tokens.get(t).getType();
            if (type == JavaLexer.COMMENT || type == JavaLexer.LINE_COMMENT) {
                return ", ";
            }
            sb.append(tokens.get(t).getText());
        }
        return sb.toString();
    }
}
