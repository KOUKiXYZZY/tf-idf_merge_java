package jmerge.region;

import java.util.List;

/**
 * マージの禁止領域 1 つ。開始の印の行から終了の印の行まで（印の行を含む）。
 *
 * @param startLine 開始の印の行（ファイルでの行番号、1 始まり）
 * @param endLine   終了の印の行
 * @param lines     領域の行（ファイルに書かれたまま）
 */
@lombok.Value
public class Region {
    RegionKind kind;
    String id;
    int startLine;
    int endLine;
    List<String> lines;
}
