package jmerge;

import java.util.List;

/**
 * left と right で違いのあるメンバー 1 つについての調査結果。
 *
 * @param key   Foo#calc(int) の形
 * @param hunks 差分のかたまりごとの判定（上から順）
 */
public record MemberReview(String key, int leftLine, int rightLine, int mergedLine, List<HunkChoice> hunks) {
}
