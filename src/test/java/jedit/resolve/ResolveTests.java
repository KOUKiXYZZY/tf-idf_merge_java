package jedit.resolve;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.symbols.SymbolDb;

/** 型の解決のテスト。一時フォルダにソースとシンボル表を作って解く。依存ライブラリなしの main。 */
public final class ResolveTests {
    private static int passed;
    private static int failed;

    private static final String BASE = """
            package p;
            import java.util.*;
            public class Base<T> {
                protected List<T> items = new ArrayList<>();
                public T first() { return items.get(0); }
                public <T> T same(T value) { return value; }
                public void put(Object o) {}
                public void put(String s) {}
                public void put(int i) {}
                public void put(long l) {}
                public void put(Integer boxed, Object... rest) {}
                public void run(Runnable r) {}
                public void run(java.util.concurrent.Callable<String> c) {}
                public void one(Runnable r) {}
                public static int count(String s) { return s.length(); }
            }
            """;

    private static final String KIND = "package p;\npublic enum Kind { A, B }\n";

    private static final String POINT = "package p;\npublic record Point(int x, String label) {}\n";

    private static final String USE = """
            package p;
            import java.util.*;
            import static p.Base.count;
            public class Use extends Base<String> {
                int value;
                String name;
                void m(Map<String, List<Integer>> map, Unknown u) {
                    first();
                    same(1);
                    put("x");
                    put(1);
                    put(1L);
                    put('c');
                    put(new Object());
                    put(null);
                    put(Integer.valueOf(1));
                    put(1, "a", "b");
                    run(() -> {});
                    one(() -> {});
                    count(name);
                    String value = name;
                    value.length();
                    map.get("k").get(0).intValue();
                    for (var e : map.entrySet()) {
                        e.getKey().isEmpty();
                        e.getValue().size();
                    }
                    var list = new ArrayList<>();
                    list.get(0).hashCode();
                    Kind.valueOf("A").ordinal();
                    Kind.values();
                    new Point(1, "a").label().trim();
                    u.anything();
                    int[] arr = {1};
                    arr.clone();
                    List.of("a").get(0).chars();
                    Optional.empty();
                    List<Object> objects = List.of("t");
                    var strings = List.of("v");
                    Object o = name;
                    if (o instanceof String s) {
                        s.strip();
                    }
                    if (!(o instanceof Map.Entry<?, ?> entry)) {
                        return;
                    }
                    entry.getKey();
                }
                class Inner {
                    void k() {
                        first();
                        outerOnly();
                    }
                }
                void outerOnly() {}
            }
            """;

    private static final String CHILD = """
            package p;
            public class Child extends Missing {
                void f(String s) {}
                static void helper(long x) {}
                void g() {
                    f("a");
                    h();
                    helper(1);
                    toString();
                }
            }
            """;

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("jedit-resolve-test");
        Path src = Files.createDirectories(dir.resolve("src/p"));
        Files.writeString(src.resolve("Base.java"), BASE);
        Files.writeString(src.resolve("Kind.java"), KIND);
        Files.writeString(src.resolve("Point.java"), POINT);
        Files.writeString(src.resolve("Use.java"), USE);
        Files.writeString(src.resolve("Child.java"), CHILD);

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
        eq("receiver of outer call", "p.Use", r.receiverType(call(src, "outerOnly()", 0)));

        // 宣言のシグネチャ
        MethodEdit m = src.methods("m").get(0);
        eq("signature", "p.Use.m(java.util.Map<java.lang.String, java.util.List<java.lang.Integer>>, Unknown) : void",
                String.valueOf(r.signature(m)));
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
        List<CallEdit> matches = all.stream().filter(c -> c.text().equals(text)).toList();
        if (nth >= matches.size()) {
            throw new IllegalStateException("no such call: " + text + " #" + nth + " in "
                    + all.stream().map(CallEdit::text).toList());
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
