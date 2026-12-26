package jedit.resolve;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.CallEdit;
import jedit.MethodEdit;
import jedit.ast.decl.ConstructorDecl;
import jedit.ast.decl.MethodDecl;
import jedit.ast.expr.ConstructorCall;
import jedit.ast.expr.Expression;
import jedit.ast.expr.MethodCall;
import jedit.ast.expr.ObjectCreation;

/**
 * ソース 1 ファイルを解いた結果。型は java.util.List<java.lang.String> のような文字列で返す。
 * 決められなかったものは null（型の一部だけ決められなかったときは、その部分が ? になる）。
 */
public final class Resolution {
    /** 解決できなかった呼び出し。 */
    @lombok.Value
    public static class Unresolved {
        int line;
        String text;
        String reason;
    }

    @lombok.Value
    static class Call {
        ResolvedMethod target;
        JavaType type;
        JavaType yobidashiMoto;
        String reason;
        int line;
        String text;
    }

    final Map<ParserRuleContext, JavaType> types = new IdentityHashMap<>();
    final Map<ParserRuleContext, Call> calls = new IdentityHashMap<>();
    final Map<ParserRuleContext, ResolvedMethod> signatures = new IdentityHashMap<>();
    final List<ParserRuleContext> callOrder = new ArrayList<>();

    Resolution() {
    }

    /** 呼び出し先の宣言。決められなければ null。 */
    public ResolvedMethod target(CallEdit call) {
        Call c = calls.get(call.context());
        return c == null ? null : c.target();
    }

    /** 呼び出しの式の型（型引数を当てはめた戻り値の型。new なら生成される型）。 */
    public String typeOf(CallEdit call) {
        Call c = calls.get(call.context());
        return c == null ? null : print(c.type());
    }

    /** 呼び出しの受け手の型。受け手を書いていない呼び出しでは、メソッドが見つかったクラス。 */
    public String yobidashiMotoType(CallEdit call) {
        Call c = calls.get(call.context());
        return c == null ? null : print(c.yobidashiMoto());
    }

    /** 解決できなかった理由。解決できていれば null。 */
    public String reason(CallEdit call) {
        Call c = calls.get(call.context());
        return c == null ? "not visited" : c.reason();
    }

    /** メソッド宣言のシグネチャ（型名を完全修飾名に直したもの）。 */
    public ResolvedMethod signature(MethodEdit method) {
        return signatures.get(method.context());
    }

    /** 式のノード（expression）の型。 */
    public String typeOf(ParserRuleContext expression) {
        return print(types.get(expression));
    }

    // 構文のクラスから引く。どれも既存のメソッドに回す。edit() が null なら、target と yobidashiMotoType は null、reason は "not visited"。

    /** 呼び出し先の宣言（target(CallEdit) と同じ）。 */
    public ResolvedMethod target(MethodCall call) {
        return call.edit() == null ? null : target(call.edit());
    }

    /** new で呼ばれるコンストラクタ（target(CallEdit) と同じ）。 */
    public ResolvedMethod target(ObjectCreation creation) {
        return creation.edit() == null ? null : target(creation.edit());
    }

    /** this(...) / super(...) で呼ばれるコンストラクタ（target(CallEdit) と同じ）。 */
    public ResolvedMethod target(ConstructorCall call) {
        return call.edit() == null ? null : target(call.edit());
    }

    /** 呼び出しの受け手の型（yobidashiMotoType(CallEdit) と同じ）。 */
    public String yobidashiMotoType(MethodCall call) {
        return call.edit() == null ? null : yobidashiMotoType(call.edit());
    }

    /** 解決できなかった理由（reason(CallEdit) と同じ）。 */
    public String reason(MethodCall call) {
        return call.edit() == null ? "not visited" : reason(call.edit());
    }

    /** 解決できなかった理由（reason(CallEdit) と同じ）。 */
    public String reason(ObjectCreation creation) {
        return creation.edit() == null ? "not visited" : reason(creation.edit());
    }

    /** 解決できなかった理由（reason(CallEdit) と同じ）。 */
    public String reason(ConstructorCall call) {
        return call.edit() == null ? "not visited" : reason(call.edit());
    }

    /** 式の型（typeOf(expression.node().context()) と同じ）。 */
    public String typeOf(Expression expression) {
        return typeOf(expression.node().context());
    }

    /** メソッド宣言のシグネチャ（signature(MethodEdit) と同じ）。 */
    public ResolvedMethod signature(MethodDecl method) {
        return method.edit() == null ? null : signature(method.edit());
    }

    /** コンストラクタ宣言のシグネチャ（signature(MethodEdit) と同じ）。record の短い形のコンストラクタでは null。 */
    public ResolvedMethod signature(ConstructorDecl constructor) {
        return constructor.edit() == null ? null : signature(constructor.edit());
    }

    /** 解決した呼び出しの個数。 */
    public int resolvedCount() {
        int count = 0;
        for (Call c : calls.values()) {
            if (c.target() != null) {
                count++;
            }
        }
        return count;
    }

    /** 解決できなかった呼び出し（出現順）。 */
    public List<Unresolved> unresolved() {
        List<Unresolved> list = new ArrayList<>();
        for (ParserRuleContext ctx : callOrder) {
            Call c = calls.get(ctx);
            if (c.target() == null && c.reason() != null) {
                list.add(new Unresolved(c.line(), c.text(), c.reason()));
            }
        }
        return list;
    }

    private static String print(JavaType type) {
        if (type == null || type instanceof JavaType.Unknown || type instanceof JavaType.TypeRef
                || type instanceof JavaType.PackageRef || type instanceof JavaType.Lambda) {
            return null;
        }
        return type.toString();
    }
}
