package jmerge;

/** 設定。変更するたびに新しいものを返す。 */
public final class Options {
    /** 行の差分の方式。 */
    public enum Algorithm {
        /** Myers 法（既定）。 */
        MYERS,
        /** Myers 法の、メモリを抑えた版。 */
        MYERS_LINEAR_SPACE
    }

    /** 内部用。差分の取り方。 */
    public final Algorithm algorithm;
    /** 内部用。unified diff で、違いの前後に出す行数。 */
    public final int context;
    /** 内部用。unified diff の見出しに出す left の名前。 */
    public final String leftName;
    /** 内部用。unified diff の見出しと report() に出す right の名前。 */
    public final String rightName;
    /** 内部用。手動マージの調査で、どちらの類似度もこれ未満なら NEITHER にする値。 */
    public final double lowScore;
    /** 内部用。手動マージの調査で、left と right の類似度の差がこれ未満なら UNCLEAR にする値。 */
    public final double margin;
    /** 内部用。類似度の語に、コメントの中の単語を含めるか。 */
    public final boolean comments;

    private Options(Algorithm algorithm, int context, String leftName, String rightName,
                    double lowScore, double margin, boolean comments) {
        this.algorithm = algorithm;
        this.context = context;
        this.leftName = leftName;
        this.rightName = rightName;
        this.lowScore = lowScore;
        this.margin = margin;
        this.comments = comments;
    }

    public static Options defaults() {
        return new Options(Algorithm.MYERS, 3, "left", "right", 0.2, 0.1, false);
    }

    /** 行の差分の方式。 */
    public Options algorithm(Algorithm value) {
        return new Options(value, context, leftName, rightName, lowScore, margin, comments);
    }

    /** unified diff で、違いの前後に出す行数（既定 3）。 */
    public Options context(int lines) {
        return new Options(algorithm, lines, leftName, rightName, lowScore, margin, comments);
    }

    /** unified diff の見出しに出す名前（既定 left / right）。 */
    public Options names(String left, String right) {
        return new Options(algorithm, context, left, right, lowScore, margin, comments);
    }

    /**
     * 手動マージの調査のしきい値。どちらの類似度も lowScore 未満なら NEITHER、
     * 差が margin 未満なら UNCLEAR（既定 0.2 と 0.1）。
     */
    public Options thresholds(double lowScore, double margin) {
        return new Options(algorithm, context, leftName, rightName, lowScore, margin, comments);
    }

    /** 類似度の語に、コメントの中の単語を含めるか（既定は含めない）。 */
    public Options commentsAsTerms(boolean include) {
        return new Options(algorithm, context, leftName, rightName, lowScore, margin, include);
    }
}
