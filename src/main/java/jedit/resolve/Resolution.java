package jedit.resolve;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.CallEdit;
import jedit.MethodEdit;

/**
 * ソース 1 ファイルを解いた結果。型は java.util.List<java.lang.String> のような文字列で返す。
 * 決められなかったものは null（型の一部だけ決められなかったときは、その部分が ? になる）。
 */
public final class Resolution {
    /** 解決できなかった呼び出し。 */
    public static final class Unresolved {
        private final int line;
        private final String text;
        private final String reason;

        public Unresolved(int line, String text, String reason) {
            this.line = line;
            this.text = text;
            this.reason = reason;
        }

        public int line() {
            return line;
        }

        public String text() {
            return text;
        }

        public String reason() {
            return reason;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Unresolved)) {
                return false;
            }
            Unresolved other = (Unresolved) o;
            return line == other.line
                    && java.util.Objects.equals(text, other.text)
                    && java.util.Objects.equals(reason, other.reason);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(line, text, reason);
        }

        @Override
        public String toString() {
            return "Unresolved[line=" + line + ", text=" + text + ", reason=" + reason + "]";
        }
    }

    static final class Call {
        private final ResolvedMethod target;
        private final JavaType type;
        private final JavaType receiver;
        private final String reason;
        private final int line;
        private final String text;

        Call(ResolvedMethod target, JavaType type, JavaType receiver, String reason, int line, String text) {
            this.target = target;
            this.type = type;
            this.receiver = receiver;
            this.reason = reason;
            this.line = line;
            this.text = text;
        }

        public ResolvedMethod target() {
            return target;
        }

        public JavaType type() {
            return type;
        }

        public JavaType receiver() {
            return receiver;
        }

        public String reason() {
            return reason;
        }

        public int line() {
            return line;
        }

        public String text() {
            return text;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Call)) {
                return false;
            }
            Call other = (Call) o;
            return java.util.Objects.equals(target, other.target)
                    && java.util.Objects.equals(type, other.type)
                    && java.util.Objects.equals(receiver, other.receiver)
                    && java.util.Objects.equals(reason, other.reason)
                    && line == other.line
                    && java.util.Objects.equals(text, other.text);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(target, type, receiver, reason, line, text);
        }

        @Override
        public String toString() {
            return "Call[target=" + target + ", type=" + type + ", receiver=" + receiver + ", reason=" + reason + ", line=" + line + ", text=" + text + "]";
        }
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
    public String receiverType(CallEdit call) {
        Call c = calls.get(call.context());
        return c == null ? null : print(c.receiver());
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
