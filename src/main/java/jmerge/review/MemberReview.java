package jmerge.review;

import java.util.List;

/**
 * left と right で違いのあるメンバー 1 つについての調査結果。
 *
 * @param key   Foo#calc(int) の形
 * @param hunks 差分の差分ブロックごとの判定（上から順）
 */
@lombok.Value
public class MemberReview {
    String key;
    int leftLine;
    int rightLine;
    int mergedLine;
    List<HunkChoice> hunks;
}
