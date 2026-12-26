package jedit.resolve;

import jedit.Compat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.ast.decl.MethodDecl;
import jedit.ast.expr.Expression;
import jedit.ast.expr.MethodCall;
import jedit.ast.expr.Name;
import jedit.ast.expr.ObjectCreation;
import jedit.symbols.SymbolDb;

/** 型の解決のテスト。一時フォルダにソースとシンボル表を作って解く。依存ライブラリなしの main。 */
public final class ResolveTests {
    private static int passed;
    private static int failed;

    private static final String BASE = "package p;\n"
            + "import java.util.*;\n"
            + "public class Base<T> {\n"
            + "    protected List<T> items = new ArrayList<>();\n"
            + "    public T first() { return items.get(0); }\n"
            + "    public <T> T same(T value) { return value; }\n"
            + "    public void put(Object o) {}\n"
            + "    public void put(String s) {}\n"
            + "    public void put(int i) {}\n"
            + "    public void put(long l) {}\n"
            + "    public void put(Integer boxed, Object... rest) {}\n"
            + "    public void run(Runnable r) {}\n"
            + "    public void run(java.util.concurrent.Callable<String> c) {}\n"
            + "    public void one(Runnable r) {}\n"
            + "    public static int count(String s) { return s.length(); }\n"
            + "}\n";

    private static final String KIND = "package p;\npublic enum Kind { A, B }\n";

    private static final String POINT = "package p;\npublic record Point(int x, String label) {}\n";

    private static final String USE = "package p;\n"
            + "import java.util.*;\n"
            + "import static p.Base.count;\n"
            + "public class Use extends Base<String> {\n"
            + "    int value;\n"
            + "    String name;\n"
            + "    void m(Map<String, List<Integer>> map, Unknown u) {\n"
            + "        first();\n"
            + "        same(1);\n"
            + "        put(\"x\");\n"
            + "        put(1);\n"
            + "        put(1L);\n"
            + "        put('c');\n"
            + "        put(new Object());\n"
            + "        put(null);\n"
            + "        put(Integer.valueOf(1));\n"
            + "        put(1, \"a\", \"b\");\n"
            + "        run(() -> {});\n"
            + "        one(() -> {});\n"
            + "        count(name);\n"
            + "        String value = name;\n"
            + "        value.length();\n"
            + "        map.get(\"k\").get(0).intValue();\n"
            + "        for (var e : map.entrySet()) {\n"
            + "            e.getKey().isEmpty();\n"
            + "            e.getValue().size();\n"
            + "        }\n"
            + "        var list = new ArrayList<>();\n"
            + "        list.get(0).hashCode();\n"
            + "        Kind.valueOf(\"A\").ordinal();\n"
            + "        Kind.values();\n"
            + "        new Point(1, \"a\").label().trim();\n"
            + "        u.anything();\n"
            + "        int[] arr = {1};\n"
            + "        arr.clone();\n"
            + "        List.of(\"a\").get(0).chars();\n"
            + "        Optional.empty();\n"
            + "        List<Object> objects = List.of(\"t\");\n"
            + "        var strings = List.of(\"v\");\n"
            + "        Object o = name;\n"
            + "        if (o instanceof String s) {\n"
            + "            s.strip();\n"
            + "        }\n"
            + "        if (!(o instanceof Map.Entry<?, ?> entry)) {\n"
            + "            return;\n"
            + "        }\n"
            + "        entry.getKey();\n"
            + "    }\n"
            + "    class Inner {\n"
            + "        void k() {\n"
            + "            first();\n"
            + "            outerOnly();\n"
            + "        }\n"
            + "    }\n"
            + "    void outerOnly() {}\n"
            + "}\n";

    private static final String CHILD = "package p;\n"
            + "public class Child extends Missing {\n"
            + "    void f(String s) {}\n"
            + "    static void helper(long x) {}\n"
            + "    void g() {\n"
            + "        f(\"a\");\n"
            + "        h();\n"
            + "        helper(1);\n"
            + "        toString();\n"
            + "    }\n"
            + "}\n";

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("jedit-resolve-test");
        Path src = Files.createDirectories(dir.resolve("src/p"));
        Compat.writeString(src.resolve("Base.java"), BASE);
        Compat.writeString(src.resolve("Kind.java"), KIND);
        Compat.writeString(src.resolve("Point.java"), POINT);
        Compat.writeString(src.resolve("Use.java"), USE);
        Compat.writeString(src.resolve("Child.java"), CHILD);

        try (SymbolDb db = SymbolDb.open(dir.resolve("symbols.db"))) {
            db.indexJdk();
            db.indexSources(dir.resolve("src"));
            symbolTable(db);
            long before = db.stats().get("methods");
            db.indexJdk();
            db.indexSources(dir.resolve("src"));
            eq("reindex: unchanged input adds nothing", String.valueOf(before), String.valueOf(db.stats().get("methods")));

            TypeResolver resolver = new TypeResolver(db);
            use(resolver, JavaSource.parse(USE));
            child(resolver, JavaSource.parse(CHILD));
            astClasses(resolver, JavaSource.parse(USE));
        }

        System.out.println(passed + " passed, " + failed + " failed");
        System.out.println(failed == 0 ? "ALL PASSED" : "FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static void symbolTable(SymbolDb db) {
        eq("jdk: List.get returns E", "E", db.methods("java.util.List", "get").get(0).returnType());
        eq("jdk: nested type", "INTERFACE", db.type("java.util.Map.Entry").kind());
        eq("source: record kind", "RECORD", db.type("p.Point").kind());
        eq("source: record accessor", "java.lang.String", db.methods("p.Point", "label").get(0).returnType());
        eq("source: record constructor", "[int, java.lang.String]",
                db.constructors("p.Point").get(0).paramTypes().toString());
        eq("source: enum values", "p.Kind[]", db.methods("p.Kind", "values").get(0).returnType());
        eq("source: enum parent", "java.lang.Enum<p.Kind>", db.relations("p.Kind").get(0).parentType());
        eq("source: parent with type argument", "p.Base<java.lang.String>", db.relations("p.Use").get(0).parentType());
        eq("source: field type", "java.util.List<T>", db.field("p.Base", "items").type());
        eq("source: default constructor", "1", String.valueOf(db.constructors("p.Use").size()));
    }

    private static void use(TypeResolver resolver, JavaSource src) {
        Resolution r = resolver.resolve(src);

        // 型引数の置き換え
        target(r, src, "first()", 0, "p.Base.first() : T");
        type(r, src, "first()", 0, "java.lang.String");
        // メソッドの型変数とクラスの型変数が同名
        type(r, src, "same(1)", 0, "java.lang.Integer");

        // オーバーロード
        target(r, src, "put(\"x\")", 0, "p.Base.put(java.lang.String) : void");
        target(r, src, "put(1)", 0, "p.Base.put(int) : void");
        target(r, src, "put(1L)", 0, "p.Base.put(long) : void");
        target(r, src, "put('c')", 0, "p.Base.put(int) : void");
        target(r, src, "put(new Object())", 0, "p.Base.put(java.lang.Object) : void");
        target(r, src, "put(null)", 0, "p.Base.put(java.lang.String) : void");
        target(r, src, "put(Integer.valueOf(1))", 0, "p.Base.put(java.lang.Object) : void");
        target(r, src, "put(1, \"a\", \"b\")", 0, "p.Base.put(java.lang.Integer, java.lang.Object[]) : void");

        // ラムダの実引数: 候補が複数残るなら選ばない。1 つなら決まる
        target(r, src, "run(() -> {})", 0, null);
        eq("reason: lambda", TypeResolver.LAMBDA_ARG, r.reason(call(src, "run(() -> {})", 0)));
        target(r, src, "one(() -> {})", 0, "p.Base.one(java.lang.Runnable) : void");

        // static import、ローカル変数がフィールドを隠す
        target(r, src, "count(name)", 0, "p.Base.count(java.lang.String) : int");
        target(r, src, "length()", 0, "java.lang.String.length() : int");

        // 連鎖、拡張 for と var
        target(r, src, "intValue()", 0, "java.lang.Integer.intValue() : int");
        type(r, src, "get(\"k\")", 0, "java.util.List<java.lang.Integer>");
        target(r, src, "isEmpty()", 0, "java.lang.String.isEmpty() : boolean");
        target(r, src, "size()", 0, "java.util.List.size() : int");

        // 型引数が不明な型から先は埋めない
        type(r, src, "ArrayList<>()", 0, "java.util.ArrayList<?>");
        type(r, src, "get(0)", 1, null);
        target(r, src, "hashCode()", 0, null);
        eq("reason: receiver", TypeResolver.NO_RECEIVER, r.reason(call(src, "hashCode()", 0)));

        // enum と record の暗黙のメンバー
        target(r, src, "valueOf(\"A\")", 0, "p.Kind.valueOf(java.lang.String) : p.Kind");
        target(r, src, "ordinal()", 0, "java.lang.Enum.ordinal() : int");
        type(r, src, "values()", 0, "p.Kind[]");
        target(r, src, "Point(1, \"a\")", 0, "p.Point(int, java.lang.String)");
        target(r, src, "label()", 0, "p.Point.label() : java.lang.String");
        target(r, src, "trim()", 0, "java.lang.String.trim() : java.lang.String");

        // 表にない型
        target(r, src, "anything()", 0, null);
        eq("reason: type not in table", TypeResolver.NO_PARENT, r.reason(call(src, "anything()", 0)));

        // パターン変数、配列、総称メソッド
        target(r, src, "strip()", 0, "java.lang.String.strip() : java.lang.String");
        target(r, src, "getKey()", 1, "java.util.Map.Entry.getKey() : K");
        type(r, src, "clone()", 0, "int[]");
        target(r, src, "chars()", 0, "java.lang.String.chars() : java.util.stream.IntStream");
        type(r, src, "empty()", 0, "java.util.Optional<?>");
        // 渡す先の型がある場所では、型引数を実引数だけから決めない
        type(r, src, "of(\"t\")", 0, "java.util.List<?>");
        type(r, src, "of(\"v\")", 0, "java.util.List<java.lang.String>");

        // 内側のクラスから外側のクラスのメンバー
        target(r, src, "first()", 1, "p.Base.first() : T");
        target(r, src, "outerOnly()", 0, "p.Use.outerOnly() : void");
        eq("receiver of outer call", "p.Use", r.yobidashiMotoType(call(src, "outerOnly()", 0)));

        // 宣言のシグネチャ
        MethodEdit m = src.methods("m").get(0);
        eq("signature", "p.Use.m(java.util.Map<java.lang.String, java.util.List<java.lang.Integer>>, Unknown) : void",
                String.valueOf(r.signature(m)));
    }

    private static void astClasses(TypeResolver resolver, JavaSource src) {
        Resolution r = resolver.resolve(src);
        // 既存の API と同じ答えになる
        for (CallEdit c : src.calls()) {
            if (!(c.ast() instanceof MethodCall)) {
                continue;
            }
            MethodCall m = (MethodCall) c.ast();
            eq("ast target of " + c.text(), String.valueOf(r.target(c)), String.valueOf(r.target(m)));
            eq("ast type of " + c.text(), String.valueOf(r.typeOf(c)), String.valueOf(r.typeOf((Expression) m)));
            eq("ast receiver of " + c.text(), String.valueOf(r.yobidashiMotoType(c)), String.valueOf(r.yobidashiMotoType(m)));
            eq("ast reason of " + c.text(), String.valueOf(r.reason(c)), String.valueOf(r.reason(m)));
        }
        for (CallEdit c : src.creations()) {
            eq("ast target of new " + c.text(), String.valueOf(r.target(c)), String.valueOf(r.target((ObjectCreation) c.ast())));
        }
        for (MethodEdit m : src.methods()) {
            eq("ast signature of " + m.name(), String.valueOf(r.signature(m)), String.valueOf(r.signature((MethodDecl) m.ast())));
        }
        // 型の解決で絞ってから書き換える
        MethodCall first = src.find(MethodCall.class, c -> c.name().equals("first")).get(0);
        eq("ast: target owner", "p.Base", r.target(first).owner());
        eq("ast: type of a name", "java.lang.String", r.typeOf(src.find(Name.class, n -> n.name().equals("name")).get(0)));
    }

    private static void child(TypeResolver resolver, JavaSource src) {
        Resolution r = resolver.resolve(src);
        // 親の型が表にない: 自分が宣言していて型が完全に一致するものだけ決める
        target(r, src, "f(\"a\")", 0, "p.Child.f(java.lang.String) : void");
        target(r, src, "h()", 0, null);
        eq("reason: parent", TypeResolver.NO_PARENT, r.reason(call(src, "h()", 0)));
        target(r, src, "helper(1)", 0, null);
        target(r, src, "toString()", 0, null);
    }

    private static CallEdit call(JavaSource src, String text, int nth) {
        List<CallEdit> all = new java.util.ArrayList<>(src.calls());
        all.addAll(src.creations());
        List<CallEdit> matches = all.stream().filter(c -> c.text().equals(text)).collect(java.util.stream.Collectors.toList());
        if (nth >= matches.size()) {
            throw new IllegalStateException("no such call: " + text + " #" + nth + " in "
                    + all.stream().map(CallEdit::text).collect(java.util.stream.Collectors.toList()));
        }
        return matches.get(nth);
    }

    private static void target(Resolution r, JavaSource src, String text, int nth, String expected) {
        ResolvedMethod m = r.target(call(src, text, nth));
        eq("target of " + text + " #" + nth, String.valueOf(expected), String.valueOf(m));
    }

    private static void type(Resolution r, JavaSource src, String text, int nth, String expected) {
        eq("type of " + text + " #" + nth, String.valueOf(expected), String.valueOf(r.typeOf(call(src, text, nth))));
    }

    private static void eq(String name, String expected, String actual) {
        if (Objects.equals(expected, actual)) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
            System.out.println("  expected: " + expected);
            System.out.println("  actual:   " + actual);
        }
    }
}
