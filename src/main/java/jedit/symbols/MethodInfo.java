package jedit.symbols;

import java.util.List;

/**
 * メソッドまたはコンストラクタ 1 つの宣言。
 *
 * @param owner      宣言している型の完全修飾名
 * @param kind       METHOD / CONSTRUCTOR
 * @param paramTypes 仮引数の型（完全修飾名に直した文字列。型変数はそのまま）
 * @param returnType 戻り値の型。コンストラクタでは null
 * @param typeParams メソッド自身の型引数。"T"、"T extends X" の形
 */
public final class MethodInfo {
    private final String owner;
    private final String kind;
    private final String name;
    private final List<String> paramTypes;
    private final String returnType;
    private final List<String> typeParams;
    private final String accessModifier;
    private final boolean isStatic;
    private final boolean isAbstract;
    private final boolean isVarargs;
    private final int line;

    public MethodInfo(String owner, String kind, String name, List<String> paramTypes, String returnType,
            List<String> typeParams, String accessModifier, boolean isStatic, boolean isAbstract,
            boolean isVarargs, int line) {
        this.owner = owner;
        this.kind = kind;
        this.name = name;
        this.paramTypes = paramTypes;
        this.returnType = returnType;
        this.typeParams = typeParams;
        this.accessModifier = accessModifier;
        this.isStatic = isStatic;
        this.isAbstract = isAbstract;
        this.isVarargs = isVarargs;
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

    public List<String> paramTypes() {
        return paramTypes;
    }

    public String returnType() {
        return returnType;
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

    public boolean isAbstract() {
        return isAbstract;
    }

    public boolean isVarargs() {
        return isVarargs;
    }

    public int line() {
        return line;
    }


    public boolean isConstructor() {
        return kind.equals("CONSTRUCTOR");
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MethodInfo)) {
            return false;
        }
        MethodInfo other = (MethodInfo) o;
        return java.util.Objects.equals(owner, other.owner)
                && java.util.Objects.equals(kind, other.kind)
                && java.util.Objects.equals(name, other.name)
                && java.util.Objects.equals(paramTypes, other.paramTypes)
                && java.util.Objects.equals(returnType, other.returnType)
                && java.util.Objects.equals(typeParams, other.typeParams)
                && java.util.Objects.equals(accessModifier, other.accessModifier)
                && isStatic == other.isStatic
                && isAbstract == other.isAbstract
                && isVarargs == other.isVarargs
                && line == other.line;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(owner, kind, name, paramTypes, returnType, typeParams, accessModifier, isStatic, isAbstract, isVarargs, line);
    }

    @Override
    public String toString() {
        return "MethodInfo[owner=" + owner + ", kind=" + kind + ", name=" + name + ", paramTypes=" + paramTypes + ", returnType=" + returnType + ", typeParams=" + typeParams + ", accessModifier=" + accessModifier + ", isStatic=" + isStatic + ", isAbstract=" + isAbstract + ", isVarargs=" + isVarargs + ", line=" + line + "]";
    }
}
