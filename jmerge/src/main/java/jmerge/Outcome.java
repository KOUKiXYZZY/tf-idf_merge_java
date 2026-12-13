package jmerge;

/** takeLeft() / drop() の結果。 */
public enum Outcome {
    /** そのまま行った（left の記述で置き換えた、足した、消した）。 */
    TAKEN,
    /** right の禁止領域を残し、それ以外を left の内容にした。 */
    MERGED,
    /** 禁止領域に守られているので、何もしなかった。 */
    PROTECTED,
    /** 禁止領域の置き場所が決められないので、何もしなかった。 */
    CONFLICT
}
