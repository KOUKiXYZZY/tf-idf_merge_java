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
@lombok.Value
public class MethodInfo {
    String owner;
    String kind;
    String name;
    List<String> paramTypes;
    String returnType;
    List<String> typeParams;
    String accessModifier;
    boolean isStatic;
    boolean isAbstract;
    boolean isVarargs;
    int line;


    public boolean isConstructor() {
        return kind.equals("CONSTRUCTOR");
    }
}
