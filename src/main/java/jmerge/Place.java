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
public final class Place {
    private final Region region;
    private final boolean anchoredBefore;
    private final boolean anchoredAfter;
    private final List<String> leftOnlyLines;

    public Place(Region region, boolean anchoredBefore, boolean anchoredAfter, List<String> leftOnlyLines) {
        this.region = region;
        this.anchoredBefore = anchoredBefore;
        this.anchoredAfter = anchoredAfter;
        this.leftOnlyLines = leftOnlyLines;
    }

    public Region region() {
        return region;
    }

    public boolean anchoredBefore() {
        return anchoredBefore;
    }

    public boolean anchoredAfter() {
        return anchoredAfter;
    }

    public List<String> leftOnlyLines() {
        return leftOnlyLines;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Place)) {
            return false;
        }
        Place other = (Place) o;
        return java.util.Objects.equals(region, other.region)
                && anchoredBefore == other.anchoredBefore
                && anchoredAfter == other.anchoredAfter
                && java.util.Objects.equals(leftOnlyLines, other.leftOnlyLines);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(region, anchoredBefore, anchoredAfter, leftOnlyLines);
    }

    @Override
    public String toString() {
        return "Place[region=" + region + ", anchoredBefore=" + anchoredBefore + ", anchoredAfter=" + anchoredAfter + ", leftOnlyLines=" + leftOnlyLines + "]";
    }
}
