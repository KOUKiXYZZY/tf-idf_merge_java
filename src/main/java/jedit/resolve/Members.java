package jedit.resolve;

import jedit.Compat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jedit.resolve.JavaType.ArrayType;
import jedit.resolve.JavaType.ClassType;
import jedit.resolve.JavaType.Primitive;
import jedit.resolve.JavaType.TypeVar;
import jedit.symbols.FieldInfo;
import jedit.symbols.MethodInfo;
import jedit.symbols.SymbolDb;
import jedit.symbols.TypeInfo;
import jedit.symbols.TypeRelation;

/** シンボル表の上で、継承をたどってメンバーを探す。部分型かどうかも答える。 */
final class Members {
    /** 当てはまるかどうか。MAYBE は、表に情報が足りず決められないこと。 */
    enum Fit { YES, NO, MAYBE }

    /** 探した結果。complete が false なら、親の型が表になく、見落としがあり得る。 */
    static final class Lookup<T> {
        private final T value;
        private final boolean complete;

        Lookup(T value, boolean complete) {
            this.value = value;
            this.complete = complete;
        }

        public T value() {
            return value;
        }

        public boolean complete() {
            return complete;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Lookup<?>)) {
                return false;
            }
            Lookup<?> other = (Lookup<?>) o;
            return java.util.Objects.equals(value, other.value)
                    && complete == other.complete;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(value, complete);
        }

        @Override
        public String toString() {
            return "Lookup[value=" + value + ", complete=" + complete + "]";
        }
    }

    /** オーバーロードの候補 1 つ。メソッド自身の型変数は名前の末尾に # を付けて区別する。 */
    static final class Candidate {
        private final MethodInfo info;
        private final List<JavaType> params;
        private final List<JavaType> erasedParams;
        private final JavaType returnType;
        private final List<String> methodVars;

        Candidate(MethodInfo info, List<JavaType> params, List<JavaType> erasedParams, JavaType returnType,
                List<String> methodVars) {
            this.info = info;
            this.params = params;
            this.erasedParams = erasedParams;
            this.returnType = returnType;
            this.methodVars = methodVars;
        }

        public MethodInfo info() {
            return info;
        }

        public List<JavaType> params() {
            return params;
        }

        public List<JavaType> erasedParams() {
            return erasedParams;
        }

        public JavaType returnType() {
            return returnType;
        }

        public List<String> methodVars() {
            return methodVars;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Candidate)) {
                return false;
            }
            Candidate other = (Candidate) o;
            return java.util.Objects.equals(info, other.info)
                    && java.util.Objects.equals(params, other.params)
                    && java.util.Objects.equals(erasedParams, other.erasedParams)
                    && java.util.Objects.equals(returnType, other.returnType)
                    && java.util.Objects.equals(methodVars, other.methodVars);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(info, params, erasedParams, returnType, methodVars);
        }

        @Override
        public String toString() {
            return "Candidate[info=" + info + ", params=" + params + ", erasedParams=" + erasedParams + ", returnType=" + returnType + ", methodVars=" + methodVars + "]";
        }
    }

    private static final class Ancestors {
        private final List<ClassType> types;
        private final boolean complete;

        Ancestors(List<ClassType> types, boolean complete) {
            this.types = types;
            this.complete = complete;
        }

        public List<ClassType> types() {
            return types;
        }

        public boolean complete() {
            return complete;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Ancestors)) {
                return false;
            }
            Ancestors other = (Ancestors) o;
            return java.util.Objects.equals(types, other.types)
                    && complete == other.complete;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(types, complete);
        }

        @Override
        public String toString() {
            return "Ancestors[types=" + types + ", complete=" + complete + "]";
        }
    }

    private static final Map<String, List<String>> WIDENING = Compat.mapOf(
            "byte", Compat.listOf("short", "int", "long", "float", "double"),
            "short", Compat.listOf("int", "long", "float", "double"),
            "char", Compat.listOf("int", "long", "float", "double"),
            "int", Compat.listOf("long", "float", "double"),
            "long", Compat.listOf("float", "double"),
            "float", Compat.listOf("double"));

    static final Map<String, String> BOXES = Compat.mapOf(
            "boolean", "java.lang.Boolean", "byte", "java.lang.Byte", "short", "java.lang.Short",
            "char", "java.lang.Character", "int", "java.lang.Integer", "long", "java.lang.Long",
            "float", "java.lang.Float", "double", "java.lang.Double", "void", "java.lang.Void");

    private final SymbolDb db;
    private final Map<ClassType, Ancestors> ancestorCache = new HashMap<>();
    private final Map<String, Set<String>> visibleVarCache = new HashMap<>();
    private final Map<String, Optional<Integer>> functionalArityCache = new HashMap<>();
    /** いま解いているファイルの最上位の型。private なメンバーが見えるかどうかに使う。 */
    Set<String> currentTopLevels = Compat.setOf();

    Members(SymbolDb db) {
        this.db = db;
    }

    SymbolDb db() {
        return db;
    }

    // ---------------------------------------------------------------- 型引数

    List<String> typeParams(String fqn) {
        TypeInfo info = db.type(fqn);
        return info == null ? Compat.listOf() : info.typeParamNames();
    }

    /** その型の宣言の中で見えている型変数の名前（自分と、外側の型のもの）。 */
    Set<String> visibleTypeVars(String fqn) {
        return visibleVarCache.computeIfAbsent(fqn, key -> {
            Set<String> names = new LinkedHashSet<>();
            TypeInfo info = db.type(key);
            while (info != null) {
                names.addAll(info.typeParamNames());
                info = info.outerFqn() == null ? null : db.type(info.outerFqn());
            }
            return names;
        });
    }

    /** 型変数の名前 → 境界（境界がなければ Object）。自分と外側の型のもの。 */
    private Map<String, JavaType> typeVarBounds(String fqn) {
        Map<String, JavaType> bounds = new HashMap<>();
        Set<String> visible = visibleTypeVars(fqn);
        TypeInfo info = db.type(fqn);
        while (info != null) {
            for (String param : info.typeParams()) {
                String bound = TypeInfo.paramBound(param);
                bounds.putIfAbsent(TypeInfo.paramName(param),
                        bound == null ? JavaType.OBJECT : JavaType.parse(bound, visible));
            }
            info = info.outerFqn() == null ? null : db.type(info.outerFqn());
        }
        return bounds;
    }

    /** 受け手の型の型引数を、宣言の型変数に対応づける。raw 型なら null。 */
    private Map<String, JavaType> substitution(ClassType type) {
        List<String> names = typeParams(type.fqn());
        if (names.isEmpty()) {
            return Compat.mapOf();
        }
        if (names.size() != type.args().size()) {
            return null;
        }
        Map<String, JavaType> map = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            map.put(names.get(i), type.args().get(i));
        }
        return map;
    }

    // ---------------------------------------------------------------- 継承

    private boolean isInterface(TypeInfo info) {
        return info.kind().equals("INTERFACE") || info.kind().equals("ANNOTATION");
    }

    boolean isInterface(String fqn) {
        TypeInfo info = db.type(fqn);
        return info != null && isInterface(info);
    }

    /** 直接の親（型引数を置き換え済み）。classes が true ならスーパークラス、false ならインターフェース。 */
    private List<ClassType> parents(ClassType type, TypeInfo info, boolean classes) {
        List<ClassType> list = new ArrayList<>();
        Map<String, JavaType> map = substitution(type);
        Set<String> visible = visibleTypeVars(type.fqn());
        for (TypeRelation relation : db.relations(type.fqn())) {
            boolean isClass = !isInterface(info) && relation.relation().equals("EXTENDS");
            if (isClass != classes) {
                continue;
            }
            JavaType parent = JavaType.parse(relation.parentType(), visible);
            parent = map == null ? parent.erasure(Compat.mapOf()) : parent.substitute(map);
            if (parent instanceof ClassType) {
                ClassType c = (ClassType) parent;
                list.add(c);
            }
        }
        return list;
    }

    /** スーパークラス。インターフェースや、親が書かれていない型では Object。表にない型では null。 */
    ClassType superclass(ClassType type) {
        TypeInfo info = db.type(type.fqn());
        if (info == null) {
            return null;
        }
        List<ClassType> classes = parents(type, info, true);
        return classes.isEmpty() ? JavaType.OBJECT : classes.get(0);
    }

    /** 自分、スーパークラスの列、インターフェース（幅優先）、の順に並べた祖先。 */
    private Ancestors ancestors(ClassType type) {
        Ancestors cached = ancestorCache.get(type);
        if (cached != null) {
            return cached;
        }
        List<ClassType> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        boolean complete = true;
        Deque<ClassType> interfaces = new ArrayDeque<>();
        ClassType current = type;
        while (current != null && seen.add(current.fqn())) {
            TypeInfo info = db.type(current.fqn());
            if (info == null) {
                complete = false;
                break;
            }
            result.add(current);
            interfaces.addAll(parents(current, info, false));
            List<ClassType> classes = parents(current, info, true);
            current = classes.isEmpty() ? null : classes.get(0);
        }
        while (!interfaces.isEmpty()) {
            ClassType next = interfaces.removeFirst();
            if (!seen.add(next.fqn())) {
                continue;
            }
            TypeInfo info = db.type(next.fqn());
            if (info == null) {
                complete = false;
                continue;
            }
            result.add(next);
            interfaces.addAll(parents(next, info, false));
        }
        if (seen.add("java.lang.Object") && db.type("java.lang.Object") != null) {
            result.add(JavaType.OBJECT); // インターフェースも Object のメンバーを持つ
        }
        Ancestors ancestors = new Ancestors(result, complete);
        ancestorCache.put(type, ancestors);
        return ancestors;
    }

    /** type を、祖先 target の型として見た形（型引数つき）。祖先でなければ null。 */
    ClassType asSuper(JavaType type, String target) {
        if (type instanceof ClassType) {
            ClassType c = (ClassType) type;
            for (ClassType ancestor : ancestors(c).types()) {
                if (ancestor.fqn().equals(target)) {
                    return ancestor;
                }
            }
        }
        return null;
    }

    /** s が t の部分型か（型引数は見ない。消去した型どうしで比べる）。 */
    Fit subtype(JavaType s, JavaType t) {
        if (!(isValue(s) && isValue(t))) {
            return Fit.MAYBE;
        }
        if (s.equals(t)) {
            return Fit.YES;
        }
        if (s instanceof JavaType.Null) {
            return t instanceof Primitive ? Fit.NO : Fit.YES;
        }
        if (s instanceof Primitive) {
            Primitive ps = (Primitive) s;
            return t instanceof Primitive && widens(ps.name(), ((Primitive) t).name()) ? Fit.YES : Fit.NO;
        }
        if (t instanceof Primitive) {
            return Fit.NO;
        }
        if (s instanceof TypeVar || t instanceof TypeVar) {
            return Fit.MAYBE;
        }
        if (t.equals(JavaType.OBJECT)) {
            return Fit.YES;
        }
        if (s instanceof ArrayType) {
            ArrayType as = (ArrayType) s;
            if (t instanceof ArrayType) {
                ArrayType at = (ArrayType) t;
                if (as.component() instanceof Primitive || at.component() instanceof Primitive) {
                    return as.component().equals(at.component()) ? Fit.YES : Fit.NO;
                }
                return subtype(as.component(), at.component());
            }
            return t instanceof ClassType && (((ClassType) t).fqn().equals("java.lang.Cloneable")
                    || ((ClassType) t).fqn().equals("java.io.Serializable")) ? Fit.YES : Fit.NO;
        }
        if (s instanceof ClassType && t instanceof ClassType) {
            if (((ClassType) s).fqn().equals(((ClassType) t).fqn())) {
                return Fit.YES;
            }
            Ancestors ancestors = ancestors(new ClassType(((ClassType) s).fqn(), Compat.listOf()));
            for (ClassType ancestor : ancestors.types()) {
                if (ancestor.fqn().equals(((ClassType) t).fqn())) {
                    return Fit.YES;
                }
            }
            return ancestors.complete() ? Fit.NO : Fit.MAYBE;
        }
        return Fit.NO;
    }

    private static boolean isValue(JavaType t) {
        return !(t instanceof JavaType.Unknown || t instanceof JavaType.TypeRef
                || t instanceof JavaType.PackageRef || t instanceof JavaType.Lambda);
    }

    static boolean widens(String from, String to) {
        return from.equals(to) || WIDENING.getOrDefault(from, Compat.listOf()).contains(to);
    }

    static JavaType box(JavaType type) {
        return type instanceof Primitive && BOXES.containsKey(((Primitive) type).name())
                ? new ClassType(BOXES.get(((Primitive) type).name()), Compat.listOf()) : type;
    }

    /** ラッパー型ならプリミティブ型、そうでなければ null。 */
    static Primitive unbox(JavaType type) {
        if (type instanceof ClassType) {
            ClassType c = (ClassType) type;
            for (Map.Entry<String, String> e : BOXES.entrySet()) {
                if (e.getValue().equals(c.fqn()) && !e.getKey().equals("void")) {
                    return new Primitive(e.getKey());
                }
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- メンバーを探す

    private boolean privateVisible(String owner) {
        TypeInfo info = db.type(owner);
        while (info != null && info.outerFqn() != null) {
            info = db.type(info.outerFqn());
        }
        return info != null && currentTopLevels.contains(info.fqn());
    }

    /**
     * フィールドの型を探す。見つからなければ value は null。
     *
     * @param staticAccess 型名を通したアクセスなら true（型引数の置き換えをしない）
     */
    Lookup<JavaType> field(ClassType receiver, String name, boolean staticAccess) {
        Ancestors ancestors = ancestors(receiver);
        boolean first = true;
        for (ClassType owner : ancestors.types()) {
            FieldInfo field = db.field(owner.fqn(), name);
            boolean visible = field != null
                    && (first || !"private".equals(field.accessModifier()) || privateVisible(owner.fqn()));
            first = false;
            if (!visible) {
                continue;
            }
            JavaType type = JavaType.parse(field.type(), visibleTypeVars(owner.fqn()));
            Map<String, JavaType> map = substitution(owner);
            if (!staticAccess) {
                type = map == null ? type.erasure(typeVarBounds(owner.fqn())) : type.substitute(map);
            }
            return new Lookup<>(type.upperBound(), true);
        }
        return new Lookup<>(null, ancestors.complete());
    }

    /** 型 owner、またはその祖先が持つ入れ子型 name の完全修飾名。なければ null。 */
    String memberType(String owner, String name) {
        for (ClassType ancestor : ancestors(new ClassType(owner, Compat.listOf())).types()) {
            if (db.type(ancestor.fqn() + "." + name) != null) {
                return ancestor.fqn() + "." + name;
            }
        }
        return null;
    }

    /** 受け手の型とその祖先から、指定した名前のメソッドを集める。上書きされたものは除く。 */
    Lookup<List<Candidate>> methods(ClassType receiver, String name, boolean staticAccess) {
        Ancestors ancestors = ancestors(receiver);
        Map<String, Candidate> byKey = new LinkedHashMap<>();
        boolean first = true;
        for (ClassType owner : ancestors.types()) {
            for (MethodInfo info : db.methods(owner.fqn(), name)) {
                if (!first && "private".equals(info.accessModifier()) && !privateVisible(owner.fqn())) {
                    continue;
                }
                Candidate candidate = candidate(owner, info, staticAccess);
                String key = candidate.erasedParams().toString();
                Candidate existing = byKey.get(key);
                if (existing == null || overrides(info.owner(), existing.info().owner())) {
                    byKey.put(key, candidate);
                }
            }
            first = false;
        }
        return new Lookup<>(new ArrayList<>(byKey.values()), ancestors.complete());
    }

    /** あとから見つかった newOwner のメソッドが、oldOwner の同じシグネチャのメソッドを上書きしているか。 */
    private boolean overrides(String newOwner, String oldOwner) {
        return !newOwner.equals(oldOwner)
                && subtype(new ClassType(newOwner, Compat.listOf()), new ClassType(oldOwner, Compat.listOf())) == Fit.YES;
    }

    /** その型が直接宣言しているコンストラクタ。 */
    Lookup<List<Candidate>> constructors(ClassType type) {
        if (db.type(type.fqn()) == null) {
            return new Lookup<>(Compat.listOf(), false);
        }
        List<Candidate> list = new ArrayList<>();
        for (MethodInfo info : db.constructors(type.fqn())) {
            list.add(candidate(type, info, false));
        }
        return new Lookup<>(list, true);
    }

    private Candidate candidate(ClassType owner, MethodInfo info, boolean staticAccess) {
        Set<String> visible = new HashSet<>(visibleTypeVars(owner.fqn()));
        Map<String, JavaType> bounds = new HashMap<>(typeVarBounds(owner.fqn()));
        Map<String, JavaType> rename = new HashMap<>();
        List<String> methodVars = new ArrayList<>();
        for (String param : info.typeParams()) {
            String name = TypeInfo.paramName(param);
            visible.add(name);
            methodVars.add(name + "#");
            rename.put(name, new TypeVar(name + "#"));
        }
        for (String param : info.typeParams()) {
            String bound = TypeInfo.paramBound(param);
            bounds.put(TypeInfo.paramName(param), bound == null ? JavaType.OBJECT : JavaType.parse(bound, visible));
        }
        Map<String, JavaType> map = staticAccess ? Compat.mapOf() : substitution(owner);
        boolean raw = map == null;

        List<JavaType> params = new ArrayList<>();
        List<JavaType> erased = new ArrayList<>();
        for (String text : info.paramTypes()) {
            JavaType declared = JavaType.parse(text, visible);
            JavaType erasure = declared.erasure(bounds);
            erased.add(erasure);
            params.add(raw ? erasure : declared.substitute(rename).substitute(map));
        }
        JavaType returnType;
        if (info.isConstructor()) {
            returnType = owner;
        } else {
            JavaType declared = JavaType.parse(info.returnType(), visible);
            returnType = raw ? declared.erasure(bounds) : declared.substitute(rename).substitute(map);
        }
        return new Candidate(info, params, erased, returnType, methodVars);
    }

    /**
     * 関数型インターフェースなら、その抽象メソッドの仮引数の個数。決められなければ null。
     */
    Integer functionalArity(String fqn) {
        return functionalArityCache.computeIfAbsent(fqn, key -> {
            Ancestors ancestors = ancestors(new ClassType(key, Compat.listOf()));
            if (!ancestors.complete()) {
                return Optional.empty();
            }
            Set<String> shapes = new HashSet<>();
            for (ClassType owner : ancestors.types()) {
                if (owner.fqn().equals("java.lang.Object")) {
                    continue;
                }
                for (MethodInfo m : db.methods(owner.fqn())) {
                    int n = m.paramTypes().size();
                    boolean fromObject = (m.name().equals("equals") && n == 1)
                            || (m.name().equals("hashCode") && n == 0) || (m.name().equals("toString") && n == 0);
                    if (m.isAbstract() && !m.isStatic() && !fromObject) {
                        shapes.add(m.name() + "/" + n);
                    }
                }
            }
            if (shapes.size() != 1) {
                return Optional.empty();
            }
            String shape = shapes.iterator().next();
            return Optional.of(Integer.parseInt(shape.substring(shape.indexOf('/') + 1)));
        }).orElse(null);
    }
}
