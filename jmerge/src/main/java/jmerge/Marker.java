package jmerge;

/** 禁止領域の印 1 つ。start が true なら開始、false なら終了。 */
public final class Marker {
    private final RegionKind kind;
    private final boolean start;
    private final String id;
    private final int line;

    public Marker(RegionKind kind, boolean start, String id, int line) {
        this.kind = kind;
        this.start = start;
        this.id = id;
        this.line = line;
    }

    public RegionKind kind() {
        return kind;
    }

    public boolean start() {
        return start;
    }

    public String id() {
        return id;
    }

    public int line() {
        return line;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Marker)) {
            return false;
        }
        Marker other = (Marker) o;
        return java.util.Objects.equals(kind, other.kind)
                && start == other.start
                && java.util.Objects.equals(id, other.id)
                && line == other.line;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(kind, start, id, line);
    }

    @Override
    public String toString() {
        return "Marker[kind=" + kind + ", start=" + start + ", id=" + id + ", line=" + line + "]";
    }
}
