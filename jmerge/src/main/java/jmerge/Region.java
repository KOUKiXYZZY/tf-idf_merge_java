package jmerge;

import java.util.List;

/**
 * マージの禁止領域 1 つ。開始の印の行から終了の印の行まで（印の行を含む）。
 *
 * @param startLine 開始の印の行（ファイルでの行番号、1 始まり）
 * @param endLine   終了の印の行
 * @param lines     領域の行（ファイルに書かれたまま）
 */
public final class Region {
    private final RegionKind kind;
    private final String id;
    private final int startLine;
    private final int endLine;
    private final List<String> lines;

    public Region(RegionKind kind, String id, int startLine, int endLine, List<String> lines) {
        this.kind = kind;
        this.id = id;
        this.startLine = startLine;
        this.endLine = endLine;
        this.lines = lines;
    }

    public RegionKind kind() {
        return kind;
    }

    public String id() {
        return id;
    }

    public int startLine() {
        return startLine;
    }

    public int endLine() {
        return endLine;
    }

    public List<String> lines() {
        return lines;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Region)) {
            return false;
        }
        Region other = (Region) o;
        return java.util.Objects.equals(kind, other.kind)
                && java.util.Objects.equals(id, other.id)
                && startLine == other.startLine
                && endLine == other.endLine
                && java.util.Objects.equals(lines, other.lines);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(kind, id, startLine, endLine, lines);
    }

    @Override
    public String toString() {
        return "Region[kind=" + kind + ", id=" + id + ", startLine=" + startLine + ", endLine=" + endLine + ", lines=" + lines + "]";
    }
}
