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
public final class TypeInfo {
    private final String fqn;
    private final String packageName;
    private final String simpleName;
    private final String outerFqn;
    private final String kind;
    private final List<String> typeParams;
    private final String accessModifier;
    private final boolean isStatic;
    private final boolean isFinal;
    private final boolean isAbstract;
    private final String origin;
    private final String originPath;
    private final int line;

    public TypeInfo(String fqn, String packageName, String simpleName, String outerFqn, String kind,
            List<String> typeParams, String accessModifier, boolean isStatic, boolean isFinal,
            boolean isAbstract, String origin, String originPath, int line) {
        this.fqn = fqn;
        this.packageName = packageName;
        this.simpleName = simpleName;
        this.outerFqn = outerFqn;
        this.kind = kind;
        this.typeParams = typeParams;
        this.accessModifier = accessModifier;
        this.isStatic = isStatic;
        this.isFinal = isFinal;
        this.isAbstract = isAbstract;
        this.origin = origin;
        this.originPath = originPath;
        this.line = line;
    }

    public String fqn() {
        return fqn;
    }

    public String packageName() {
        return packageName;
    }

    public String simpleName() {
        return simpleName;
    }

    public String outerFqn() {
        return outerFqn;
    }

    public String kind() {
        return kind;
    }

    public List<String> typeParams() {
        return typeParams;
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

    public boolean isAbstract() {
        return isAbstract;
    }

    public String origin() {
        return origin;
    }

    public String originPath() {
        return originPath;
    }

    public int line() {
        return line;
    }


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

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TypeInfo)) {
            return false;
        }
        TypeInfo other = (TypeInfo) o;
        return java.util.Objects.equals(fqn, other.fqn)
                && java.util.Objects.equals(packageName, other.packageName)
                && java.util.Objects.equals(simpleName, other.simpleName)
                && java.util.Objects.equals(outerFqn, other.outerFqn)
                && java.util.Objects.equals(kind, other.kind)
                && java.util.Objects.equals(typeParams, other.typeParams)
                && java.util.Objects.equals(accessModifier, other.accessModifier)
                && isStatic == other.isStatic
                && isFinal == other.isFinal
                && isAbstract == other.isAbstract
                && java.util.Objects.equals(origin, other.origin)
                && java.util.Objects.equals(originPath, other.originPath)
                && line == other.line;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(fqn, packageName, simpleName, outerFqn, kind, typeParams, accessModifier, isStatic, isFinal, isAbstract, origin, originPath, line);
    }

    @Override
    public String toString() {
        return "TypeInfo[fqn=" + fqn + ", packageName=" + packageName + ", simpleName=" + simpleName + ", outerFqn=" + outerFqn + ", kind=" + kind + ", typeParams=" + typeParams + ", accessModifier=" + accessModifier + ", isStatic=" + isStatic + ", isFinal=" + isFinal + ", isAbstract=" + isAbstract + ", origin=" + origin + ", originPath=" + originPath + ", line=" + line + "]";
    }
}
