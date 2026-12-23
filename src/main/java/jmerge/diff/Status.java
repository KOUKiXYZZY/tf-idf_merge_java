package jmerge.diff;

/** 組の状態。 */
public enum Status {
    /** 両方にあり、空白・改行・コメント以外が同じ。 */
    SAME,
    /** 両方にあり、違いがある。 */
    CHANGED,
    /** left にしかない。 */
    LEFT_ONLY,
    /** right にしかない。 */
    RIGHT_ONLY
}
