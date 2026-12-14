package jedit.resolve;

import jedit.Compat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jedit.resolve.JavaType.ArrayType;
import jedit.resolve.JavaType.ClassType;
import jedit.resolve.JavaType.Lambda;
import jedit.resolve.JavaType.Primitive;
import jedit.resolve.JavaType.TypeVar;
import jedit.resolve.JavaType.Wildcard;
import jedit.resolve.Members.Candidate;
import jedit.resolve.Members.Fit;
import jedit.symbols.TypeInfo;

/**
 * オーバーロードの選択と、総称メソッドの型引数の当てはめ。
 *
 * 選び方は Java の規則の 3 段階（そのまま → ボクシングあり → 可変長引数）に沿う。
 * 当てはまるかどうかは消去した型で判定し、決めきれないときは「不明」（null）を返す。
 */
final class Overloads {
    private final Members members;

    Overloads(Members members) {
        this.members = members;
    }

    /**
     * @param complete    候補の集め方に見落としがないか（親の型がすべて表にあるか）
     * @param receiver    受け手の型の完全修飾名（complete が false のときに使う。分からなければ null）
     * @param scopeBounds 呼び出し側で見えている型変数の境界
     * @return 選んだ候補。決められなければ null
     */
    Candidate select(List<Candidate> candidates, List<JavaType> args, boolean complete, String receiver,
                     Map<String, JavaType> scopeBounds) {
        int n = args.size();
        List<Candidate> arityOk = new ArrayList<>();
        for (Candidate c : candidates) {
            int k = c.params().size();
            if (k == n || (c.info().isVarargs() && n >= k - 1)) {
                arityOk.add(c);
            }
        }
        if (arityOk.isEmpty()) {
            return null;
        }
        if (!complete) {
            // 見えていない親に、より合うオーバーロードや上書きがあるかもしれない。
            // 受け手の型そのものが宣言していて、型が完全に一致するものだけ採る
            for (Candidate c : arityOk) {
                if (c.info().owner().equals(receiver) && exact(c, args, scopeBounds)) {
                    return c;
                }
            }
            return null;
        }

        List<Map<Candidate, Fit>> phases = new ArrayList<>();
        for (int phase = 1; phase <= 3; phase++) {
            Map<Candidate, Fit> fits = new HashMap<>();
            for (Candidate c : arityOk) {
                fits.put(c, applicable(c, args, phase, scopeBounds));
            }
            phases.add(fits);
        }
        for (int phase = 1; phase <= 3; phase++) {
            Map<Candidate, Fit> fits = phases.get(phase - 1);
            List<Candidate> yes = new ArrayList<>();
            boolean maybe = false;
            for (Candidate c : arityOk) {
                if (fits.get(c) == Fit.YES) {
                    yes.add(c);
                } else if (fits.get(c) == Fit.MAYBE) {
                    maybe = true;
                }
            }
            if (maybe) {
                // 決めきれない候補がある。この段階以降であり得る候補が 1 つだけなら、それに決まる
                Set<Candidate> possible = new LinkedHashSet<>();
                for (int later = phase; later <= 3; later++) {
                    for (Candidate c : arityOk) {
                        if (phases.get(later - 1).get(c) != Fit.NO) {
                            possible.add(c);
                        }
                    }
                }
                return possible.size() == 1 ? possible.iterator().next() : null;
            }
            if (!yes.isEmpty()) {
                return mostSpecific(yes, n, phase == 3);
            }
        }
        return null;
    }

    private boolean exact(Candidate c, List<JavaType> args, Map<String, JavaType> scopeBounds) {
        if (c.params().size() != args.size()) {
            return false;
        }
        for (int i = 0; i < args.size(); i++) {
            JavaType arg = args.get(i);
            if (!arg.isKnown() || arg instanceof JavaType.Null
                    || !arg.erasure(scopeBounds).equals(c.erasedParams().get(i))) {
                return false;
            }
        }
        return true;
    }

    private Fit applicable(Candidate c, List<JavaType> args, int phase, Map<String, JavaType> scopeBounds) {
        int n = args.size();
        int k = c.params().size();
        boolean variable = phase == 3;
        if (variable ? !(c.info().isVarargs() && n >= k - 1) : k != n) {
            return Fit.NO;
        }
        Fit result = Fit.YES;
        for (int i = 0; i < n; i++) {
            JavaType erased;
            JavaType substituted;
            if (variable && i >= k - 1) {
                erased = component(c.erasedParams().get(k - 1));
                substituted = component(c.params().get(k - 1));
            } else {
                erased = c.erasedParams().get(i);
                substituted = c.params().get(i);
            }
            Fit fit = fit(args.get(i), erased, substituted, phase, scopeBounds);
            if (fit == Fit.NO) {
                return Fit.NO;
            }
            if (fit == Fit.MAYBE) {
                result = Fit.MAYBE;
            }
        }
        return result;
    }

    private static JavaType component(JavaType type) {
        return type instanceof ArrayType ? ((ArrayType) type).component() : JavaType.UNKNOWN;
    }

    private Fit fit(JavaType arg, JavaType param, JavaType substitutedParam, int phase,
                    Map<String, JavaType> scopeBounds) {
        if (arg instanceof Lambda) {
            Lambda lambda = (Lambda) arg;
            return lambdaFit(lambda, substitutedParam.erasure(scopeBounds));
        }
        if (arg instanceof JavaType.Unknown || arg instanceof JavaType.TypeRef || arg instanceof JavaType.PackageRef) {
            return Fit.MAYBE;
        }
        if (arg instanceof JavaType.Null) {
            return param instanceof Primitive ? Fit.NO : Fit.YES;
        }
        JavaType a = arg.upperBound().erasure(scopeBounds);
        Fit fit;
        if (a instanceof Primitive) {
            Primitive pa = (Primitive) a;
            if (param instanceof Primitive) {
                Primitive pp = (Primitive) param;
                fit = Members.widens(pa.name(), pp.name()) ? Fit.YES : Fit.NO;
            } else {
                fit = phase >= 2 ? members.subtype(Members.box(a), param) : Fit.NO;
            }
        } else if (param instanceof Primitive) {
            Primitive pp = (Primitive) param;
            Primitive unboxed = Members.unbox(a);
            fit = phase >= 2 && unboxed != null && Members.widens(unboxed.name(), pp.name()) ? Fit.YES : Fit.NO;
        } else {
            fit = members.subtype(a, param);
        }
        // 型変数の境界は最初の 1 つしか見ていないので、合わないとは言い切れない
        return fit == Fit.NO && arg instanceof TypeVar ? Fit.MAYBE : fit;
    }

    private Fit lambdaFit(Lambda lambda, JavaType param) {
        if (param instanceof JavaType.Unknown) {
            return Fit.MAYBE;
        }
        if (!(param instanceof ClassType)) {
            return Fit.NO;
        }
        ClassType c = (ClassType) param;
        TypeInfo info = members.db().type(c.fqn());
        if (info == null) {
            return Fit.MAYBE;
        }
        if (!info.kind().equals("INTERFACE")) {
            return Fit.NO;
        }
        Integer arity = members.functionalArity(c.fqn());
        return lambda.arity() >= 0 && arity != null && arity != lambda.arity() ? Fit.NO : Fit.MAYBE;
    }

    /** 候補のうち、仮引数の型がほかのどれよりも限定的なもの。1 つに決まらなければ null。 */
    private Candidate mostSpecific(List<Candidate> candidates, int n, boolean variable) {
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        Candidate best = null;
        for (Candidate a : candidates) {
            boolean beatsAll = true;
            for (Candidate b : candidates) {
                if (a != b && !moreSpecific(a, b, n, variable)) {
                    beatsAll = false;
                    break;
                }
            }
            if (beatsAll) {
                if (best != null) {
                    return null;
                }
                best = a;
            }
        }
        return best;
    }

    private boolean moreSpecific(Candidate a, Candidate b, int n, boolean variable) {
        for (int i = 0; i < n; i++) {
            if (members.subtype(expanded(a, i, variable), expanded(b, i, variable)) != Fit.YES) {
                return false;
            }
        }
        return true;
    }

    /** i 番目の実引数に対応する仮引数の型（可変長引数として選ぶ段階では、要素の型に広げる）。 */
    private static JavaType expanded(Candidate c, int i, boolean variable) {
        int k = c.erasedParams().size();
        return variable && i >= k - 1 ? component(c.erasedParams().get(k - 1)) : c.erasedParams().get(i);
    }

    // ---------------------------------------------------------------- 型引数の当てはめ

    /** メソッドの型変数ごとの制約。 */
    private static final class Bounds {
        final List<JavaType> equal = new ArrayList<>();
        final List<JavaType> lower = new ArrayList<>();
        final List<JavaType> upper = new ArrayList<>();
    }

    /**
     * 選んだ候補の戻り値の型を、実引数の型から求める。決められない型変数は不明（?）になる。
     *
     * @param explicit  呼び出しに書かれた型引数（なければ空）
     * @param hasTarget 呼び出しが、代入の右辺や実引数など「渡す先の型」がある場所に書かれているか。
     *                  その場合、実引数から下限しか決まらない型変数は渡す先の型に左右されるので、
     *                  戻り値の型引数の中では不明にする
     */
    JavaType returnType(Candidate c, List<JavaType> args, List<JavaType> explicit, boolean byVarargs,
                        boolean hasTarget) {
        JavaType result = c.returnType();
        if (!c.methodVars().isEmpty()) {
            Map<String, JavaType> solution = new HashMap<>();
            Map<String, JavaType> firm = new HashMap<>();
            if (explicit.size() == c.methodVars().size()) {
                for (int i = 0; i < explicit.size(); i++) {
                    solution.put(c.methodVars().get(i), explicit.get(i));
                }
            } else {
                Map<String, Bounds> bounds = new HashMap<>();
                for (String v : c.methodVars()) {
                    bounds.put(v, new Bounds());
                }
                int k = c.params().size();
                for (int i = 0; i < args.size(); i++) {
                    JavaType param = byVarargs && i >= k - 1 ? component(c.params().get(k - 1))
                            : i < k ? c.params().get(i) : JavaType.UNKNOWN;
                    constrain(param, args.get(i), bounds);
                }
                for (String v : c.methodVars()) {
                    solution.put(v, solve(bounds.get(v)));
                    firm.put(v, bounds.get(v).equal.isEmpty() ? JavaType.UNKNOWN : solution.get(v));
                }
            }
            result = hasTarget && !firm.isEmpty() ? substituteForTarget(result, solution, firm)
                    : result.substitute(solution);
        }
        return dropMethodVars(result).upperBound();
    }

    /** 型そのもの（と配列の要素）には解いた型を、型引数の中には確かなものだけを入れる。 */
    private static JavaType substituteForTarget(JavaType type, Map<String, JavaType> solution,
                                                Map<String, JavaType> firm) {
        if (type instanceof TypeVar) {
            return type.substitute(solution);
        }
        if (type instanceof ArrayType) {
            ArrayType a = (ArrayType) type;
            return new ArrayType(substituteForTarget(a.component(), solution, firm));
        }
        return type.substitute(firm);
    }

    /** 実引数の型 arg が仮引数の型 param に渡せる、という事実から制約を集める。 */
    private void constrain(JavaType param, JavaType arg, Map<String, Bounds> bounds) {
        if (!isValue(arg)) {
            return;
        }
        arg = arg.upperBound();
        if (param instanceof TypeVar && bounds.containsKey(((TypeVar) param).name())) {
            bounds.get(((TypeVar) param).name()).lower.add(Members.box(arg));
        } else if (param instanceof ArrayType && arg instanceof ArrayType) {
            if (!(((ArrayType) arg).component() instanceof Primitive)) {
                constrain(((ArrayType) param).component(), ((ArrayType) arg).component(), bounds);
            }
        } else if (param instanceof ClassType && !((ClassType) param).args().isEmpty()) {
            ClassType seen = members.asSuper(arg, ((ClassType) param).fqn());
            if (seen == null || seen.args().size() != ((ClassType) param).args().size()) {
                return;
            }
            for (int i = 0; i < ((ClassType) param).args().size(); i++) {
                constrainArgument(((ClassType) param).args().get(i), seen.args().get(i), bounds);
            }
        }
    }

    /** 型引数どうしの制約。p が仮引数側、a が実引数側。 */
    private void constrainArgument(JavaType p, JavaType a, Map<String, Bounds> bounds) {
        if (a instanceof JavaType.Unknown) {
            return;
        }
        if (p instanceof Wildcard) {
            Wildcard pw = (Wildcard) p;
            if (pw.bound() == null) {
                return;
            }
            if (pw.kind().equals("extends")) {
                JavaType upper = a.upperBound();
                if (pw.bound() instanceof TypeVar && bounds.containsKey(((TypeVar) pw.bound()).name())) {
                    bounds.get(((TypeVar) pw.bound()).name()).lower.add(upper);
                } else {
                    constrain(pw.bound(), upper, bounds);
                }
            } else if (pw.bound() instanceof TypeVar && bounds.containsKey(((TypeVar) pw.bound()).name())) {
                if (a instanceof Wildcard) {
                    Wildcard aw = (Wildcard) a;
                    if (aw.kind().equals("super")) {
                        bounds.get(((TypeVar) pw.bound()).name()).upper.add(aw.bound());
                    }
                } else {
                    bounds.get(((TypeVar) pw.bound()).name()).upper.add(a);
                }
            }
        } else if (p instanceof TypeVar && bounds.containsKey(((TypeVar) p).name())) {
            bounds.get(((TypeVar) p).name()).equal.add(a.upperBound());
        } else if (p instanceof ClassType && a instanceof ClassType && ((ClassType) p).fqn().equals(((ClassType) a).fqn())
                && ((ClassType) p).args().size() == ((ClassType) a).args().size()) {
            for (int i = 0; i < ((ClassType) p).args().size(); i++) {
                constrainArgument(((ClassType) p).args().get(i), ((ClassType) a).args().get(i), bounds);
            }
        } else if (p instanceof ArrayType && a instanceof ArrayType) {
            constrainArgument(((ArrayType) p).component(), ((ArrayType) a).component(), bounds);
        }
    }

    private JavaType solve(Bounds b) {
        if (!b.equal.isEmpty()) {
            return b.equal.get(0);
        }
        if (!b.lower.isEmpty()) {
            List<JavaType> distinct = new ArrayList<>(new LinkedHashSet<>(b.lower));
            if (distinct.size() == 1) {
                return distinct.get(0);
            }
            for (JavaType top : distinct) {
                boolean aboveAll = true;
                for (JavaType other : distinct) {
                    if (members.subtype(other.erasure(Compat.mapOf()), top.erasure(Compat.mapOf())) != Fit.YES) {
                        aboveAll = false;
                        break;
                    }
                }
                if (aboveAll && top instanceof ClassType && ((ClassType) top).args().isEmpty()) {
                    return top;
                }
            }
            return JavaType.UNKNOWN;
        }
        return b.upper.size() == 1 ? b.upper.get(0) : JavaType.UNKNOWN;
    }

    /** 決まらなかったメソッドの型変数（名前の末尾が #）を不明にする。 */
    static JavaType dropMethodVars(JavaType type) {
        if (type instanceof TypeVar) {
            TypeVar v = (TypeVar) type;
            return v.name().endsWith("#") ? JavaType.UNKNOWN : type;
        }
        if (type instanceof ClassType && !((ClassType) type).args().isEmpty()) {
            List<JavaType> args = new ArrayList<>();
            for (JavaType a : ((ClassType) type).args()) {
                args.add(dropMethodVars(a));
            }
            return new ClassType(((ClassType) type).fqn(), args);
        }
        if (type instanceof ArrayType) {
            ArrayType a = (ArrayType) type;
            return new ArrayType(dropMethodVars(a.component()));
        }
        if (type instanceof Wildcard && ((Wildcard) type).bound() != null) {
            return new Wildcard(((Wildcard) type).kind(), dropMethodVars(((Wildcard) type).bound()));
        }
        return type;
    }

    private static boolean isValue(JavaType t) {
        return !(t instanceof JavaType.Unknown || t instanceof JavaType.TypeRef || t instanceof JavaType.PackageRef
                || t instanceof Lambda || t instanceof JavaType.Null);
    }
}
