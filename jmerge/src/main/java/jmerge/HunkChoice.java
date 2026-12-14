package jmerge;

import java.util.List;

/**
 * left と right の差分のかたまり 1 つと、手動でマージした結果がそこでどちらを選んだか。
 *
 * @param leftLines   このかたまりの left の行（なければ空）
 * @param rightLines  このかたまりの right の行（なければ空）
 * @param mergedLines マージした結果で、このかたまりに当たる行（なければ空）
 * @param leftLine    left のファイルでの行番号
 * @param rightLine   right のファイルでの行番号
 * @param mergedLine  マージした結果のファイルでの行番号
 * @param exact       行がそのまま一致した側（LEFT / RIGHT / BOTH）。一致しなければ null
 * @param leftScore   left との類似度（0 から 1）
 * @param rightScore  right との類似度（0 から 1）
 * @param choice      判定
 * @param widened     かたまりの隣の行がマージした結果になく、範囲を広げて比べた
 */
public final class HunkChoice {
    private final List<String> leftLines;
    private final List<String> rightLines;
    private final List<String> mergedLines;
    private final int leftLine;
    private final int rightLine;
    private final int mergedLine;
    private final Choice exact;
    private final double leftScore;
    private final double rightScore;
    private final Choice choice;
    private final boolean widened;

    public HunkChoice(List<String> leftLines, List<String> rightLines, List<String> mergedLines, int leftLine,
            int rightLine, int mergedLine, Choice exact, double leftScore, double rightScore,
            Choice choice, boolean widened) {
        this.leftLines = leftLines;
        this.rightLines = rightLines;
        this.mergedLines = mergedLines;
        this.leftLine = leftLine;
        this.rightLine = rightLine;
        this.mergedLine = mergedLine;
        this.exact = exact;
        this.leftScore = leftScore;
        this.rightScore = rightScore;
        this.choice = choice;
        this.widened = widened;
    }

    public List<String> leftLines() {
        return leftLines;
    }

    public List<String> rightLines() {
        return rightLines;
    }

    public List<String> mergedLines() {
        return mergedLines;
    }

    public int leftLine() {
        return leftLine;
    }

    public int rightLine() {
        return rightLine;
    }

    public int mergedLine() {
        return mergedLine;
    }

    public Choice exact() {
        return exact;
    }

    public double leftScore() {
        return leftScore;
    }

    public double rightScore() {
        return rightScore;
    }

    public Choice choice() {
        return choice;
    }

    public boolean widened() {
        return widened;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof HunkChoice)) {
            return false;
        }
        HunkChoice other = (HunkChoice) o;
        return java.util.Objects.equals(leftLines, other.leftLines)
                && java.util.Objects.equals(rightLines, other.rightLines)
                && java.util.Objects.equals(mergedLines, other.mergedLines)
                && leftLine == other.leftLine
                && rightLine == other.rightLine
                && mergedLine == other.mergedLine
                && java.util.Objects.equals(exact, other.exact)
                && java.util.Objects.equals(leftScore, other.leftScore)
                && java.util.Objects.equals(rightScore, other.rightScore)
                && java.util.Objects.equals(choice, other.choice)
                && widened == other.widened;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(leftLines, rightLines, mergedLines, leftLine, rightLine, mergedLine, exact, leftScore, rightScore, choice, widened);
    }

    @Override
    public String toString() {
        return "HunkChoice[leftLines=" + leftLines + ", rightLines=" + rightLines + ", mergedLines=" + mergedLines + ", leftLine=" + leftLine + ", rightLine=" + rightLine + ", mergedLine=" + mergedLine + ", exact=" + exact + ", leftScore=" + leftScore + ", rightScore=" + rightScore + ", choice=" + choice + ", widened=" + widened + "]";
    }
}
