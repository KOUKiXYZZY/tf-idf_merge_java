package jedit.symbols;

import java.util.List;

/**
 * 型（クラス、インターフェース、enum、record、アノテーション）1 つの宣言。
 *
 * @param fqn         完全修飾名。入れ子は java.util.Map.Entry のようにドットでつなぐ
 * @param kind        CLASS / INTERFACE / ENUM / RECORD / ANNOTATION
 * @param typeParams  型引数。"K"、"V extends java.lang.Comparable<V>" の形
 * @param origin      JDK / JAR / SOURCE
 * @param originPath  モジュール名、jar のパス、ソースファイルのパスのいずれか
 */
@lombok.Value
public class TypeInfo {
    String fqn;
    String packageName;
    String simpleName;
    String outerFqn;
    String kind;
    List<String> typeParams;
    String accessModifier;
    boolean isStatic;
    boolean isFinal;
    boolean isAbstract;
    String origin;
    String originPath;
    int line;


    /** 型引数の名前だけ（境界を除く）。 */
    public List<String> typeParamNames() {
        return typeParams.stream().map(TypeInfo::paramName).collect(java.util.stream.Collectors.toList());
    }

    /** "T extends X" から "T" を取り出す。 */
    public static String paramName(String typeParam) {
        int space = typeParam.indexOf(' ');
        return space < 0 ? typeParam : typeParam.substring(0, space);
    }

    /** "T extends X & Y" から最初の境界 "X" を取り出す。境界がなければ null。 */
    public static String paramBound(String typeParam) {
        int at = typeParam.indexOf(" extends ");
        if (at < 0) {
            return null;
        }
        String bounds = typeParam.substring(at + " extends ".length());
        int depth = 0;
        for (int i = 0; i < bounds.length(); i++) {
            char c = bounds.charAt(i);
            if (c == '<') {
                depth++;
            } else if (c == '>') {
                depth--;
            } else if (c == '&' && depth == 0) {
                return bounds.substring(0, i).trim();
            }
        }
        return bounds.trim();
    }
}
