package jmerge.region;

import jedit.Compat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.Token;

import jedit.parser.JavaLexer;

/** 内部用。ソースから禁止領域の印を読み取る。印は行コメントだけ（文字列やブロックコメントの中のものは印にしない）。 */
public final class Regions {
    private static final Pattern MARKER = Pattern.compile("//\\s*(ADD|MOD|DEL)\\s*(開始|終了)\\s*<([^>]*)>");

    /** 内部用。読み取った禁止領域。開始行の順。 */
    public final List<Region> regions = new ArrayList<>();
    /** 内部用。対になる相手がない印。 */
    public final List<Marker> unmatched = new ArrayList<>();

    private Regions() {
    }

    /** 内部用。コメントが禁止領域の印で始まっているか。 */
    public static boolean isMarker(String comment) {
        return MARKER.matcher(comment).lookingAt();
    }

    /** 内部用。firstLine は lines の最初の要素の行番号。 */
    public static Regions parse(List<String> lines, int firstLine) {
        Regions result = new Regions();
        LinkedList<Marker> open = new LinkedList<>();
        Map<Integer, Matcher> found = new HashMap<>();
        JavaLexer lexer = new JavaLexer(CharStreams.fromString(String.join("\n", lines)));
        lexer.removeErrorListeners();
        for (Token t : lexer.getAllTokens()) {
            if (!t.getText().startsWith("//")) {
                continue;
            }
            Matcher m = MARKER.matcher(t.getText());
            if (m.lookingAt()) {
                found.put(t.getLine() - 1, m);
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            Matcher m = found.get(i);
            if (m == null) {
                continue;
            }
            Marker marker = new Marker(RegionKind.valueOf(m.group(1)), m.group(2).equals("開始"), m.group(3),
                    firstLine + i);
            if (marker.start()) {
                open.push(marker);
                continue;
            }
            Marker begin = null;
            for (Iterator<Marker> it = open.iterator(); it.hasNext(); ) {
                Marker candidate = it.next();
                if (candidate.kind() == marker.kind() && candidate.id().equals(marker.id())) {
                    begin = candidate;
                    it.remove();
                    break;
                }
            }
            if (begin == null) {
                result.unmatched.add(marker);
            } else {
                result.regions.add(new Region(marker.kind(), marker.id(), begin.line(), marker.line(),
                        Compat.copyOf(lines.subList(begin.line() - firstLine, i + 1))));
            }
        }
        result.unmatched.addAll(open);
        result.unmatched.sort(Comparator.comparingInt(Marker::line));
        result.regions.sort(Comparator.comparingInt(Region::startLine));
        return result;
    }

    /** 内部用。ソース全体から読み取る（行番号は 1 から）。 */
    public static Regions parse(String text) {
        return parse(Compat.listOf(text.split("\\R", -1)), 1);
    }

    /** 内部用。ほかの領域の中に入っているものを除く。入力は開始行の順。 */
    public static List<Region> ichibanSoto(List<Region> sorted) {
        List<Region> result = new ArrayList<>();
        int end = -1;
        for (Region r : sorted) {
            if (r.startLine() > end) {
                result.add(r);
                end = r.endLine();
            }
        }
        return result;
    }
}
