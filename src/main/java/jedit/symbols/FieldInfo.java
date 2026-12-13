package jedit.symbols;

/**
 * フィールドまたは enum 定数 1 つの宣言。
 *
 * @param kind FIELD / ENUM_CONSTANT
 */
public record FieldInfo(String owner, String kind, String name, String type, String accessModifier,
                        boolean isStatic, boolean isFinal, int line) {
}
