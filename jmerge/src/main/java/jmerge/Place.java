package jmerge;

import java.util.List;

/**
 * 禁止領域 1 つと、left の記述の中でそれを置こうとしている場所の状況。
 *
 * @param region         置こうとしている領域（right のもの）
 * @param anchoredBefore 領域の直前の行が、両方で同じ
 * @param anchoredAfter  領域の直後の行が、両方で同じ
 * @param leftOnlyLines  その位置にある left だけの行（なければ空）
 */
public record Place(Region region, boolean anchoredBefore, boolean anchoredAfter, List<String> leftOnlyLines) {
}
