package jmerge;

/** 禁止領域を left の記述のどこに置くか。 */
public enum Placement {
    /** 見つけた位置に置く。その位置に left だけの行があれば、その前。 */
    HERE,
    /** その位置にある left だけの行の前に置く。 */
    BEFORE_LEFT_LINES,
    /** その位置にある left だけの行の後ろに置く。 */
    AFTER_LEFT_LINES,
    /** その位置にある left だけの行を捨てて、領域を置く。 */
    REPLACE_LEFT_LINES,
    /** 領域を捨てる（禁止領域を守らないことになる）。 */
    DROP_REGION,
    /** このメンバーは何もしない（right のまま）。 */
    CONFLICT
}
