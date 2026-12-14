package jedit.symbols;

/**
 * フィールドまたは enum 定数 1 つの宣言。
 *
 * @param kind FIELD / ENUM_CONSTANT
 */
public final class FieldInfo {
    private final String owner;
    private final String kind;
    private final String name;
    private final String type;
    private final String accessModifier;
    private final boolean isStatic;
    private final boolean isFinal;
    private final int line;

    public FieldInfo(String owner, String kind, String name, String type, String accessModifier,
            boolean isStatic, boolean isFinal, int line) {
        this.owner = owner;
        this.kind = kind;
        this.name = name;
        this.type = type;
        this.accessModifier = accessModifier;
        this.isStatic = isStatic;
        this.isFinal = isFinal;
        this.line = line;
    }

    public String owner() {
        return owner;
    }

    public String kind() {
        return kind;
    }

    public String name() {
        return name;
    }

    public String type() {
        return type;
    }

    public String accessModifier() {
        return accessModifier;
    }

    public boolean isStatic() {
        return isStatic;
    }

    public boolean isFinal() {
        return isFinal;
    }

    public int line() {
        return line;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof FieldInfo)) {
            return false;
        }
        FieldInfo other = (FieldInfo) o;
        return java.util.Objects.equals(owner, other.owner)
                && java.util.Objects.equals(kind, other.kind)
                && java.util.Objects.equals(name, other.name)
                && java.util.Objects.equals(type, other.type)
                && java.util.Objects.equals(accessModifier, other.accessModifier)
                && isStatic == other.isStatic
                && isFinal == other.isFinal
                && line == other.line;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(owner, kind, name, type, accessModifier, isStatic, isFinal, line);
    }

    @Override
    public String toString() {
        return "FieldInfo[owner=" + owner + ", kind=" + kind + ", name=" + name + ", type=" + type + ", accessModifier=" + accessModifier + ", isStatic=" + isStatic + ", isFinal=" + isFinal + ", line=" + line + "]";
    }
}
