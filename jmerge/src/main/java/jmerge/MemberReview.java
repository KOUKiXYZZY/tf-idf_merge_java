package jmerge;

import java.util.List;

/**
 * left と right で違いのあるメンバー 1 つについての調査結果。
 *
 * @param key   Foo#calc(int) の形
 * @param hunks 差分のかたまりごとの判定（上から順）
 */
public final class MemberReview {
    private final String key;
    private final int leftLine;
    private final int rightLine;
    private final int mergedLine;
    private final List<HunkChoice> hunks;

    public MemberReview(String key, int leftLine, int rightLine, int mergedLine, List<HunkChoice> hunks) {
        this.key = key;
        this.leftLine = leftLine;
        this.rightLine = rightLine;
        this.mergedLine = mergedLine;
        this.hunks = hunks;
    }

    public String key() {
        return key;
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

    public List<HunkChoice> hunks() {
        return hunks;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MemberReview)) {
            return false;
        }
        MemberReview other = (MemberReview) o;
        return java.util.Objects.equals(key, other.key)
                && leftLine == other.leftLine
                && rightLine == other.rightLine
                && mergedLine == other.mergedLine
                && java.util.Objects.equals(hunks, other.hunks);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(key, leftLine, rightLine, mergedLine, hunks);
    }

    @Override
    public String toString() {
        return "MemberReview[key=" + key + ", leftLine=" + leftLine + ", rightLine=" + rightLine + ", mergedLine=" + mergedLine + ", hunks=" + hunks + "]";
    }
}
