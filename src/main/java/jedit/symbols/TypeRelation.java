package jedit.symbols;

/**
 * 継承関係 1 つ。
 *
 * @param relation   EXTENDS / IMPLEMENTS
 * @param parentType 親の型（型引数つきの完全修飾名。例 java.util.AbstractList<E>）
 */
public final class TypeRelation {
    private final String relation;
    private final String parentType;

    public TypeRelation(String relation, String parentType) {
        this.relation = relation;
        this.parentType = parentType;
    }

    public String relation() {
        return relation;
    }

    public String parentType() {
        return parentType;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TypeRelation)) {
            return false;
        }
        TypeRelation other = (TypeRelation) o;
        return java.util.Objects.equals(relation, other.relation)
                && java.util.Objects.equals(parentType, other.parentType);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(relation, parentType);
    }

    @Override
    public String toString() {
        return "TypeRelation[relation=" + relation + ", parentType=" + parentType + "]";
    }
}
