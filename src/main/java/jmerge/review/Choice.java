package jmerge.review;

/** 手動でマージした結果が、差分の差分ブロック 1 つについてどちらを選んだか。 */
public enum Choice {
    /** left の行と一致、または left のほうがはっきり似ている。 */
    LEFT,
    /** right の行と一致、または right のほうがはっきり似ている。 */
    RIGHT,
    /** left の行と right の行が、両方そのまま入っている。 */
    BOTH,
    /** どちらとの類似度も低い（どちらでもない書き直し）。 */
    NEITHER,
    /** 類似度の差が小さく、どちらとも言えない。 */
    UNCLEAR
}
