package jedit.symbols;

/**
 * 継承関係 1 つ。
 *
 * @param relation   EXTENDS / IMPLEMENTS
 * @param parentType 親の型（型引数つきの完全修飾名。例 java.util.AbstractList<E>）
 */
@lombok.Value
public class TypeRelation {
    String relation;
    String parentType;
}
