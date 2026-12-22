package jedit;

import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.Token;

/** 内部用。元のソースの書き方（改行コード、インデント）を調べる。 */
public final class Layout {
    private final String source;
    private final CommonTokenStream tokens;
    /** 内部用。元のソースの改行コード（\r\n が 1 つでもあれば \r\n、なければ \n）。 */
    public final String newline;

    Layout(String source, CommonTokenStream tokens) {
        this.source = source;
        this.tokens = tokens;
        this.newline = source.contains("\r\n") ? "\r\n" : "\n";
    }

    /** 指定トークンの直前にある隠しトークン（空白・コメント）を連結した文字列。 */
    String hiddenBefore(int tokenIndex) {
        StringBuilder sb = new StringBuilder();
        for (int i = tokenIndex - 1; i >= 0 && tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL; i--) {
            sb.insert(0, tokens.get(i).getText());
        }
        return sb.toString();
    }

    /** 内部用。トークンがある行の、行頭の空白。 */
    public String lineIndent(Token token) {
        int lineStart = source.lastIndexOf('\n', token.getStartIndex() - 1) + 1;
        int end = lineStart;
        while (end < source.length() && (source.charAt(end) == ' ' || source.charAt(end) == '\t')) {
            end++;
        }
        return source.substring(lineStart, end);
    }

    /** インデント 1 段ぶんの文字列。 */
    String indentUnit(String baseIndent) {
        if (baseIndent.indexOf('\t') >= 0) {
            return "\t";
        }
        int min = Integer.MAX_VALUE;
        boolean tabSeen = false;
        for (String line : source.split("\n")) {
            if (line.startsWith("\t")) {
                tabSeen = true;
                continue;
            }
            int width = 0;
            while (width < line.length() && line.charAt(width) == ' ') {
                width++;
            }
            if (width == 0 || width == line.length()) {
                continue;
            }
            char first = line.charAt(width);
            if (first == '*' || first == '\r') {
                continue; // Javadoc の続きの行や空行は数えない
            }
            min = Math.min(min, width);
        }
        if (min != Integer.MAX_VALUE) {
            return Compat.repeat(" ", min);
        }
        return tabSeen ? "\t" : "    ";
    }

    /** 複数行の断片の 2 行目以降に、インデントを足す。 */
    String reindent(String code, String indent) {
        String[] lines = Compat.strip(code).split("\\R", -1);
        return String.join(newline + indent, lines);
    }
}
