package jedit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import jedit.parser.JavaParser;

/** 構文のクラス（AstNode とその子）のテスト。依存なしの main。期待する文字列との完全一致で確かめる。失敗があれば終了コード 1。 */
public final class AstTests {
    private static int passed;
    private static int failed;

    /** 読み取りのテストの名前に使う、今のクラスの名前とソースの中身。 */
    private static String groupKind;
    private static String groupContent;

    public static void main(String[] args) {
        basics();
        names();
        calls();

        System.out.println(passed + " passed, " + failed + " failed");
        System.out.println(failed == 0 ? "ALL PASSED" : "FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- 土台（探す、たどる、共通の書き換え）

    private static void basics() {
        JavaSource s = JavaSource.parse(S("obj.bar(2, y);\n        foo();\n        a.b().c();"));
        List<MethodCall> calls = s.find(MethodCall.class);
        eq("find: source order, outer first", "obj.bar(2, y) ~ foo() ~ a.b().c() ~ a.b()", str(calls));
        eq("find: same as ast().find", "true", str(calls.equals(s.ast().find(MethodCall.class))));
        eq("find: same objects every time", "true", str(calls.get(0) == s.find(MethodCall.class).get(0)));
        eq("find: with a condition", "foo()", str(s.find(MethodCall.class, c -> c.name().equals("foo"))));
        eq("find: by a parent class", "Name Literal Name", kinds(calls.get(0).find(Expression.class)));
        eq("find: excludes itself", "a.b()", str(calls.get(2).find(MethodCall.class)));
        eq("parent: the enclosing call", "a.b().c()", str(calls.get(3).parent()));
        eq("parent: null at the root", "null", str(s.ast().parent()));
        eq("children: direct parts", "Name Literal Name", kinds(calls.get(0).children()));
        eq("children: parent of a child", "true", str(calls.get(0).children().get(0).parent() == calls.get(0)));
        eq("enclosing: nearest of the kind", "a.b().c()", str(calls.get(3).enclosing(MethodCall.class)));
        eq("enclosing: none", "null", str(calls.get(0).enclosing(MethodCall.class)));
        eq("enclosing: the root", "true", str(calls.get(0).enclosing(CompilationUnit.class) == s.ast()));
        eq("line", "4", str(calls.get(1).line()));
        eq("node: the whole call", "obj.bar(2, y)", calls.get(0).node().text());
        eq("node: qualified call", "true", str(calls.get(0).node().is(JavaParser.MemberReferenceExpressionContext.class)));
        eq("node: unqualified call", "true", str(calls.get(1).node().is(JavaParser.MethodCallExpressionContext.class)));
        eq("root: text", S("obj.bar(2, y);\n        foo();\n        a.b().c();"), s.ast().text());
        eq("no edits: text unchanged", S("obj.bar(2, y);\n        foo();\n        a.b().c();"), s.text());

        edit("replace: a call goes with its receiver", S("x = obj.wrap(a);"), S("x = a;"),
                src -> src.find(MethodCall.class).get(0).replace("a"));
        Name x = JavaSource.parse(S("x = obj.wrap(a);")).find(Name.class).get(0); // 文でも引数でもない
        throwsEx("remove: not for a name", UnsupportedOperationException.class, () -> x.remove());
        throwsEx("insertBefore: not for a name", UnsupportedOperationException.class, () -> x.insertBefore("y"));
        throwsEx("insertAfter: not for a name", UnsupportedOperationException.class, () -> x.insertAfter("y"));
    }

    // ---------------------------------------------------------------- 名前、リテラル、this、super、かっこ

    private static void names() {
        JavaSource s = group(Name.class, E("foo"), "foo");
        read("s.find(Name.class).get(1).name()", "foo", () -> s.find(Name.class).get(1).name());

        literal(E("1"), "1", "INT");
        literal(E("0x1F"), "0x1F", "INT");
        literal(E("1.5f"), "1.5f", "FLOAT");
        literal(E("'c'"), "'c'", "CHAR");
        literal(E("\"s\""), "\"s\"", "STRING");
        literal(E("true"), "true", "BOOLEAN");
        literal(E("null"), "null", "NULL");
        literal("class A { String s = \"\"\"\n  t\n  \"\"\"; }", "class A { String s = \"\"\"\n  t\n  \"\"\"; }", "TEXT_BLOCK");

        This th = first(This.class, E("this"), "this");
        read("n.qualifier()", "null", () -> th.qualifier());
        read("n.text()", "this", () -> th.text());
        This outer = first(This.class, E("Outer.this"), "Outer.this");
        read("n.qualifier()", "Outer", () -> outer.qualifier());
        read("n.text()", "Outer.this", () -> outer.text());

        Super sup = first(Super.class, E("super.foo()"), "super.foo()");
        read("n.text()", "super", () -> sup.text());
        read("kind(n.parent())", "MethodCall", () -> kind(sup.parent()));

        Parenthesized par = first(Parenthesized.class, E("(a)"), "(a)");
        read("n.inner()", "a", () -> par.inner());
    }

    private static void literal(String source, String content, String expected) {
        Literal n = first(Literal.class, source, content);
        read("n.kind()", expected, () -> n.kind());
    }

    // ---------------------------------------------------------------- フィールド、配列、呼び出し

    private static void calls() {
        FieldAccess f1 = first(FieldAccess.class, E("a.b.c"), "a.b.c");
        read("n.name()", "c", () -> f1.name());
        read("n.scope()", "a.b", () -> f1.scope());
        read("kind(n.scope())", "FieldAccess", () -> kind(f1.scope()));
        read("n.isQualifiedSuper()", "false", () -> f1.isQualifiedSuper());
        FieldAccess f2 = first(FieldAccess.class, S("super.x = 1;"), "super.x = 1;");
        read("n.name()", "x", () -> f2.name());
        read("kind(n.scope())", "Super", () -> kind(f2.scope()));
        read("n.isQualifiedSuper()", "false", () -> f2.isQualifiedSuper());
        FieldAccess f3 = first(FieldAccess.class, S("A.super.x = 1;"), "A.super.x = 1;");
        read("n.text()", "A.super.x", () -> f3.text());
        read("n.name()", "x", () -> f3.name());
        read("n.scope()", "A", () -> f3.scope());
        read("n.isQualifiedSuper()", "true", () -> f3.isQualifiedSuper());

        ArrayAccess aa = first(ArrayAccess.class, E("a[i][j]"), "a[i][j]");
        read("n.text()", "a[i][j]", () -> aa.text());
        read("n.array()", "a[i]", () -> aa.array());
        read("n.index()", "j", () -> aa.index());

        MethodCall m1 = first(MethodCall.class, E("foo(1)"), "foo(1)");
        read("n.name()", "foo", () -> m1.name());
        read("n.receiver()", "null", () -> m1.receiver());
        read("n.arguments()", "1", () -> m1.arguments());
        read("n.isQualifiedSuper()", "false", () -> m1.isQualifiedSuper());
        MethodCall m2 = first(MethodCall.class, E("obj.bar(2, y)"), "obj.bar(2, y)");
        read("n.name()", "bar", () -> m2.name());
        read("n.receiver()", "obj", () -> m2.receiver());
        read("n.arguments()", "2 ~ y", () -> m2.arguments());
        read("n.text()", "obj.bar(2, y)", () -> m2.text());
        MethodCall m3 = first(MethodCall.class, E("a.a.bar()"), "a.a.bar()");
        read("n.receiver()", "a.a", () -> m3.receiver());
        read("kind(n.receiver())", "FieldAccess", () -> kind(m3.receiver()));
        read("n.arguments()", "", () -> m3.arguments());
        MethodCall m4 = first(MethodCall.class, E("super.foo()"), "super.foo()");
        read("kind(n.receiver())", "Super", () -> kind(m4.receiver()));
        MethodCall m5 = first(MethodCall.class, E("A.super.foo(1)"), "A.super.foo(1)");
        read("n.name()", "foo", () -> m5.name());
        read("n.receiver()", "A", () -> m5.receiver());
        read("n.isQualifiedSuper()", "true", () -> m5.isQualifiedSuper());
        read("n.arguments()", "1", () -> m5.arguments());
        MethodCall m6 = first(MethodCall.class, E("obj.<T>foo(1)"), "obj.<T>foo(1)");
        read("n.name()", "foo", () -> m6.name());
        read("n.receiver()", "obj", () -> m6.receiver());
        read("n.arguments()", "1", () -> m6.arguments());
        MethodCall m7 = first(MethodCall.class, E("super.<T>foo(1)"), "super.<T>foo(1)");
        read("n.name()", "foo", () -> m7.name());
        read("kind(n.receiver())", "Super", () -> kind(m7.receiver()));
        MethodCall m8 = first(MethodCall.class, S("<T>foo(1);"), "<T>foo(1);");
        read("n.name()", "foo", () -> m8.name());
        read("n.receiver()", "null", () -> m8.receiver());
        read("n.text()", "<T>foo(1)", () -> m8.text());

        String src1 = "class A { A() { this(1); } }";
        ConstructorCall c1 = first(ConstructorCall.class, src1, src1);
        read("n.isThis()", "true", () -> c1.isThis());
        read("n.isSuper()", "false", () -> c1.isSuper());
        read("n.arguments()", "1", () -> c1.arguments());
        read("n.text()", "this(1)", () -> c1.text());
        read("s.find(MethodCall.class)", "", () -> JavaSource.parse(src1).find(MethodCall.class));
        String src2 = "class A { A() { super(1, 2); } }";
        ConstructorCall c2 = first(ConstructorCall.class, src2, src2);
        read("n.isThis()", "false", () -> c2.isThis());
        read("n.isSuper()", "true", () -> c2.isSuper());
        read("n.arguments()", "1 ~ 2", () -> c2.arguments());
        String src3 = "class A { A() { outer.super(1); } }";
        ConstructorCall c3 = first(ConstructorCall.class, src3, src3);
        read("n.isSuper()", "true", () -> c3.isSuper());
        read("n.text()", "outer.super(1)", () -> c3.text());
        read("n.arguments()", "1", () -> c3.arguments());
        String src4 = "class A { A() { <T>this(1); } }";
        ConstructorCall c4 = first(ConstructorCall.class, src4, src4);
        read("n.isThis()", "true", () -> c4.isThis());
        read("n.arguments()", "1", () -> c4.arguments());
        String src5 = "class A { A() { <T>super(1); } }";
        ConstructorCall c5 = first(ConstructorCall.class, src5, src5);
        read("n.isSuper()", "true", () -> c5.isSuper());
        read("n.arguments()", "1", () -> c5.arguments());
    }

    // ---------------------------------------------------------------- 道具

    /** 文 1 つをメソッドの本体に入れたソース。 */
    private static String S(String statement) {
        return "class A {\n    void t() {\n        " + statement + "\n    }\n}\n";
    }

    /** 式 1 つを代入の右辺に入れたソース。 */
    private static String E(String expression) {
        return S("x = " + expression + ";");
    }

    /** メンバー 1 つをクラスに入れたソース。 */
    private static String C(String member) {
        return "class A { " + member + " }";
    }

    /** 読み取りのテストの組を始める。以後の read の名前は「クラス: 式 in 中身」になる。 */
    private static JavaSource group(Class<? extends AstNode> kind, String source, String content) {
        groupKind = kind.getSimpleName();
        groupContent = content;
        return JavaSource.parse(source);
    }

    /** 組を始めて、そのクラスの最初のものを返す。なければ null（以後の read が失敗として数える）。 */
    private static <T extends AstNode> T first(Class<T> kind, String source, String content) {
        List<T> found = group(kind, source, content).find(kind);
        return found.isEmpty() ? null : found.get(0);
    }

    /** 読み取り 1 つ。例外が出たら失敗として数える。 */
    private static void read(String expression, String expected, java.util.function.Supplier<Object> actual) {
        String value;
        try {
            value = str(actual.get());
        } catch (RuntimeException e) {
            value = "EXCEPTION: " + e;
        }
        eq(groupKind + ": " + expression + " in " + groupContent, expected, value);
    }

    /** 比べるための文字列にする。AstNode は記述、AstNode の並びは記述を「 ~ 」で、ほかの並びは空白でつなぐ。 */
    private static String str(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof AstNode) {
            return ((AstNode) value).text();
        }
        if (value instanceof List) {
            List<String> parts = new ArrayList<>();
            boolean nodes = false;
            for (Object item : (List<?>) value) {
                nodes |= item instanceof AstNode;
                parts.add(item instanceof AstNode ? ((AstNode) item).text() : String.valueOf(item));
            }
            return String.join(nodes ? " ~ " : " ", parts);
        }
        return String.valueOf(value);
    }

    /** クラスの単純名。null なら "null"。 */
    private static String kind(AstNode node) {
        return node == null ? "null" : node.getClass().getSimpleName();
    }

    /** 並びの各クラスの単純名を空白でつなぐ。 */
    private static String kinds(List<? extends AstNode> nodes) {
        List<String> names = new ArrayList<>();
        for (AstNode n : nodes) {
            names.add(kind(n));
        }
        return String.join(" ", names);
    }

    private static void edit(String name, String before, String after, Consumer<JavaSource> edits) {
        String actual;
        try {
            JavaSource s = JavaSource.parse(before);
            edits.accept(s);
            actual = s.text();
        } catch (RuntimeException e) {
            actual = "EXCEPTION: " + e;
        }
        eq(name, after, actual);
    }

    private static void eq(String name, String expected, String actual) {
        if (expected.equals(actual)) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
            System.out.println("  expected: " + show(expected));
            System.out.println("  actual:   " + show(actual));
        }
    }

    private static void throwsEx(String name, Class<? extends Throwable> type, Runnable action) {
        try {
            action.run();
            failed++;
            System.out.println("FAIL: " + name + " (no exception)");
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                passed++;
            } else {
                failed++;
                System.out.println("FAIL: " + name + " (got " + t + ")");
            }
        }
    }

    private static String show(String s) {
        return "\"" + s.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t") + "\"";
    }
}
