package jedit;

/**
 * メンバーの宣言 1 つ分の範囲: 空行を挟まずに直前に続くコメント・Javadoc・アノテーション・修飾子から、
 * 本体の } または ; まで。
 *
 * @param text       記述。1 行目は行頭から、2 行目以降は 1 行目からの字下げで表す。改行は \n
 * @param firstLine  ファイルでの最初の行（1 始まり）
 * @param lastLine   ファイルでの最後の行
 * @param indent     1 行目の字下げ
 * @param indentUnit 字下げ 1 段ぶんの文字列
 */
public final class Declaration {
    private final String text;
    private final int firstLine;
    private final int lastLine;
    private final String indent;
    private final String indentUnit;

    public Declaration(String text, int firstLine, int lastLine, String indent, String indentUnit) {
        this.text = text;
        this.firstLine = firstLine;
        this.lastLine = lastLine;
        this.indent = indent;
        this.indentUnit = indentUnit;
    }

    public String text() {
        return text;
    }

    public int firstLine() {
        return firstLine;
    }

    public int lastLine() {
        return lastLine;
    }

    public String indent() {
        return indent;
    }

    public String indentUnit() {
        return indentUnit;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Declaration)) {
            return false;
        }
        Declaration other = (Declaration) o;
        return java.util.Objects.equals(text, other.text)
                && firstLine == other.firstLine
                && lastLine == other.lastLine
                && java.util.Objects.equals(indent, other.indent)
                && java.util.Objects.equals(indentUnit, other.indentUnit);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(text, firstLine, lastLine, indent, indentUnit);
    }

    @Override
    public String toString() {
        return "Declaration[text=" + text + ", firstLine=" + firstLine + ", lastLine=" + lastLine + ", indent=" + indent + ", indentUnit=" + indentUnit + "]";
    }
}
