package jedit.resolve;

import java.util.List;

/**
 * 解決できたメソッドまたはコンストラクタの宣言。
 *
 * @param owner          宣言している型の完全修飾名
 * @param name           メソッド名。コンストラクタでは型の単純名
 * @param parameterTypes 宣言に書かれた仮引数の型（完全修飾名。型変数はそのまま）
 * @param returnType     宣言に書かれた戻り値の型。コンストラクタでは null
 * @param origin         JDK / JAR / SOURCE
 */
public final class ResolvedMethod {
    private final String owner;
    private final String name;
    private final List<String> parameterTypes;
    private final String returnType;
    private final String origin;
    private final boolean isConstructor;
    private final boolean isStatic;
    private final boolean isVarargs;

    public ResolvedMethod(String owner, String name, List<String> parameterTypes, String returnType, String origin,
            boolean isConstructor, boolean isStatic, boolean isVarargs) {
        this.owner = owner;
        this.name = name;
        this.parameterTypes = parameterTypes;
        this.returnType = returnType;
        this.origin = origin;
        this.isConstructor = isConstructor;
        this.isStatic = isStatic;
        this.isVarargs = isVarargs;
    }

    public String owner() {
        return owner;
    }

    public String name() {
        return name;
    }

    public List<String> parameterTypes() {
        return parameterTypes;
    }

    public String returnType() {
        return returnType;
    }

    public String origin() {
        return origin;
    }

    public boolean isConstructor() {
        return isConstructor;
    }

    public boolean isStatic() {
        return isStatic;
    }

    public boolean isVarargs() {
        return isVarargs;
    }


    @Override
    public String toString() {
        return owner + (isConstructor ? "" : "." + name) + "(" + String.join(", ", parameterTypes) + ")"
                + (returnType == null ? "" : " : " + returnType);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ResolvedMethod)) {
            return false;
        }
        ResolvedMethod other = (ResolvedMethod) o;
        return java.util.Objects.equals(owner, other.owner)
                && java.util.Objects.equals(name, other.name)
                && java.util.Objects.equals(parameterTypes, other.parameterTypes)
                && java.util.Objects.equals(returnType, other.returnType)
                && java.util.Objects.equals(origin, other.origin)
                && isConstructor == other.isConstructor
                && isStatic == other.isStatic
                && isVarargs == other.isVarargs;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(owner, name, parameterTypes, returnType, origin, isConstructor, isStatic, isVarargs);
    }
}
