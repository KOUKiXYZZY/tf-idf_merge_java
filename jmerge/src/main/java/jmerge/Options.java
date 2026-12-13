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

    final Algorithm algorithm;
    final int context;
    final String leftName;
    final String rightName;
    final RegionRule regionRule;
    final double lowScore;
    final double margin;
    final boolean comments;

    private Options(Algorithm algorithm, int context, String leftName, String rightName, RegionRule regionRule,
                    double lowScore, double margin, boolean comments) {
        this.algorithm = algorithm;
        this.context = context;
        this.leftName = leftName;
        this.rightName = rightName;
        this.regionRule = regionRule;
        this.lowScore = lowScore;
        this.margin = margin;
        this.comments = comments;
    }

    public static Options defaults() {
        return new Options(Algorithm.MYERS, 3, "left", "right", RegionRule.DEFAULT, 0.2, 0.1, false);
    }

    /** 行の差分の方式。 */
    public Options algorithm(Algorithm value) {
        return new Options(value, context, leftName, rightName, regionRule, lowScore, margin, comments);
    }

    /** unified diff で、違いの前後に出す行数（既定 3）。 */
    public Options context(int lines) {
        return new Options(algorithm, lines, leftName, rightName, regionRule, lowScore, margin, comments);
    }

    /** unified diff の見出しに出す名前（既定 left / right）。 */
    public Options names(String left, String right) {
        return new Options(algorithm, context, left, right, regionRule, lowScore, margin, comments);
    }

    /** takeLeft() に規則を渡さなかったときに使う、禁止領域の置き場所の規則。 */
    public Options regionRule(RegionRule rule) {
        return new Options(algorithm, context, leftName, rightName, rule, lowScore, margin, comments);
    }

    /**
     * 手動マージの調査のしきい値。どちらの類似度も lowScore 未満なら NEITHER、
     * 差が margin 未満なら UNCLEAR（既定 0.2 と 0.1）。
     */
    public Options thresholds(double lowScore, double margin) {
        return new Options(algorithm, context, leftName, rightName, regionRule, lowScore, margin, comments);
    }

    /** 類似度の語に、コメントの中の単語を含めるか（既定は含めない）。 */
    public Options commentsAsTerms(boolean include) {
        return new Options(algorithm, context, leftName, rightName, regionRule, lowScore, margin, include);
    }
}
