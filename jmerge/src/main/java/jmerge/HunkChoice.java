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
public record HunkChoice(List<String> leftLines, List<String> rightLines, List<String> mergedLines, int leftLine,
                         int rightLine, int mergedLine, Choice exact, double leftScore, double rightScore,
                         Choice choice, boolean widened) {
}
