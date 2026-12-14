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
@lombok.Value
public class ResolvedMethod {
    String owner;
    String name;
    List<String> parameterTypes;
    String returnType;
    String origin;
    boolean isConstructor;
    boolean isStatic;
    boolean isVarargs;


    @Override
    public String toString() {
        return owner + (isConstructor ? "" : "." + name) + "(" + String.join(", ", parameterTypes) + ")"
                + (returnType == null ? "" : " : " + returnType);
    }
}
