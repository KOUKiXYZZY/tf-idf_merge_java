package jedit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Token;

/**
 * 内部用。トークン列への挿入・置換・削除を記録し、まとめて文字列にする。
 *
 * ANTLR の TokenStreamRewriter と同じ考え方だが、結果が操作の登録順に左右されない:
 * 置換（削除）の範囲に含まれる別の操作は、どちらを先に登録しても捨てられる。
 * 範囲が部分的に重なる置換だけがエラーになる。
 */
public final class Rewriter {
    @lombok.Value
    private static class Replace {
        int from;
        int to;
        String text;
    }

    private final CommonTokenStream tokens;
    private final List<Replace> replaces = new ArrayList<>();
    private final Map<Integer, List<String>> before = new HashMap<>();
    private final Map<Integer, List<String>> after = new HashMap<>();

    Rewriter(CommonTokenStream tokens) {
        this.tokens = tokens;
    }

    /** 内部用。index 番目のトークンの前に text を入れる。 */
    public void insertBefore(int index, String text) {
        before.computeIfAbsent(index, k -> new ArrayList<>()).add(text);
    }

    void insertBefore(Token token, String text) {
        insertBefore(token.getTokenIndex(), text);
    }

    void insertAfter(int index, String text) {
        after.computeIfAbsent(index, k -> new ArrayList<>()).add(text);
    }

    void insertAfter(Token token, String text) {
        insertAfter(token.getTokenIndex(), text);
    }

    /** 内部用。from 番目から to 番目まで（to を含む）のトークンを text に置き換える。 */
    public void replace(int from, int to, String text) {
        replaces.add(new Replace(from, to, text));
    }

    void replace(Token from, Token to, String text) {
        replace(from.getTokenIndex(), to.getTokenIndex(), text);
    }

    void replace(Token token, String text) {
        replace(token.getTokenIndex(), token.getTokenIndex(), text);
    }

    /** 内部用。from 番目から to 番目まで（to を含む）のトークンを消す。 */
    public void delete(int from, int to) {
        replace(from, to, "");
    }

    String getText() {
        // 外側の置換を残し、その中に入っている置換は捨てる
        List<Replace> sorted = new ArrayList<>(replaces);
        sorted.sort(Comparator.comparingInt(Replace::from)
                .thenComparing(Comparator.comparingInt(Replace::to).reversed()));
        Map<Integer, Replace> kept = new HashMap<>();
        Replace last = null;
        for (Replace r : sorted) {
            if (last != null && r.from() <= last.to()) {
                if (r.to() <= last.to()) {
                    if (r.from() == last.from() && r.to() == last.to() && !r.text().equals(last.text())) {
                        throw new IllegalArgumentException("two different replacements for tokens "
                                + describe(r));
                    }
                    continue; // 含まれている
                }
                throw new IllegalArgumentException("overlapping replacements: "
                        + describe(last) + " and " + describe(r));
            }
            kept.put(r.from(), r);
            last = r;
        }

        StringBuilder sb = new StringBuilder();
        int n = tokens.size();
        int i = 0;
        while (i < n) {
            // 置換の先頭位置への「前に挿入」は残す（改名したトークンの前への挿入など）
            append(sb, before.get(i));
            Replace r = kept.get(i);
            if (r != null) {
                sb.append(r.text());
                i = r.to() + 1; // 範囲内への挿入は捨てる
                continue;
            }
            Token t = tokens.get(i);
            if (t.getType() != Token.EOF) {
                sb.append(t.getText());
            }
            append(sb, after.get(i));
            i++;
        }
        return sb.toString();
    }

    private static void append(StringBuilder sb, List<String> texts) {
        if (texts != null) {
            texts.forEach(sb::append);
        }
    }

    private String describe(Replace r) {
        Token t = tokens.get(r.from());
        return "[" + t.getLine() + ":" + (t.getCharPositionInLine() + 1) + " '" + t.getText() + "' .. token "
                + r.to() + "]";
    }
}
