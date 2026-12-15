package jedit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import jedit.parser.JavaParser;

/** 依存なしのテスト。期待する文字列との完全一致で確かめる。失敗があれば終了コード 1。 */
public final class EditTests {
    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        roundTrip();
        arguments();
        methodSignatures();
        bodies();
        removal();
        validation();
        fields();
        copying();
        copyingInOrder();
        nodes();
        declarations();
        queries();
        accessors();
        enclosingMethods();
        enclosingClasses();

        System.out.println(passed + " passed, " + failed + " failed");
        System.out.println(failed == 0 ? "ALL PASSED" : "FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- 往復

    private static void roundTrip() throws Exception {
        String crlf = "package p;\r\n\r\n/** doc */\r\npublic class A {\r\n\tint x;   // tab と CRLF\r\n\r\n"
                + "\tvoid f( int a ,int b ) { /* c */ g(a,  b); }\r\n}\r\n";
        eq("roundtrip: CRLF/tab/comment", crlf, JavaSource.parse(crlf).text());

        String sample = Compat.readString(java.nio.file.Paths.get("samples/Calc.java"), StandardCharsets.UTF_8);
        eq("roundtrip: samples/Calc.java", sample, JavaSource.parse(java.nio.file.Paths.get("samples/Calc.java")).text());

        // このライブラリ自身のソース（レコード、ラムダ、テキストブロック、switch を含む）でも往復する
        try (java.util.stream.Stream<Path> files = Files.walk(java.nio.file.Paths.get("src"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).collect(java.util.stream.Collectors.toList())) {
                String text = Compat.readString(p, StandardCharsets.UTF_8);
                JavaSource s = JavaSource.parse(text);
                eq("roundtrip: " + p.getFileName(), text, s.text());
                // 全メソッドに 1 文足しても、構文エラーにならない
                s.methods().stream().filter(MethodEdit::hasBody).forEach(m -> m.insertAtStart("int zz = 0;"));
                s.calls().forEach(c -> c.addArgument("0"));
                s.text();
                passed++;
            }
        }

        String noNewlineAtEnd = "class A {}";
        eq("roundtrip: no trailing newline", noNewlineAtEnd, JavaSource.parse(noNewlineAtEnd).text());

        throwsEx("syntax error in input", JavaSyntaxException.class,
                () -> JavaSource.parse("class A { void f( }"));
    }

    // ---------------------------------------------------------------- 実引数

    private static void arguments() {
        call("remove first", "f(a, b, c)", "f(b, c)", s -> s.calls("f").get(0).removeArgument(0));
        call("remove middle", "f(a, b, c)", "f(a, c)", s -> s.calls("f").get(0).removeArgument(1));
        call("remove last", "f(a, b, c)", "f(a, b)", s -> s.calls("f").get(0).removeArgument(2));
        call("remove all", "f(a, b, c)", "f()",
                s -> s.calls("f").get(0).removeArgument(0).removeArgument(1).removeArgument(2));
        call("remove first two", "f(a, b, c)", "f(c)",
                s -> s.calls("f").get(0).removeArgument(0).removeArgument(1));
        call("remove last two", "f(a, b, c)", "f(a)",
                s -> s.calls("f").get(0).removeArgument(1).removeArgument(2));

        call("add to empty", "f()", "f(x)", s -> s.calls("f").get(0).addArgument(0, "x"));
        call("add before single", "f(a)", "f(x, a)", s -> s.calls("f").get(0).addArgument(0, "x"));
        call("add after single", "f(a)", "f(a, x)", s -> s.calls("f").get(0).addArgument(1, "x"));
        call("add twice at same position keeps call order", "f(a)", "f(x, y, a)",
                s -> s.calls("f").get(0).addArgument(0, "x").addArgument(0, "y"));
        call("add at original position and remove", "f(a, b)", "f(x, b)",
                s -> s.calls("f").get(0).addArgument(1, "x").removeArgument(0));
        call("remove all then add", "f(a, b)", "f(x)",
                s -> s.calls("f").get(0).removeArgument(0).removeArgument(1).addArgument(0, "x"));
        call("separator follows existing style (no space)", "f(a,b)", "f(a,x,b)",
                s -> s.calls("f").get(0).addArgument(1, "x"));
        call("separator follows existing style (multi-line)",
                "f(\n    a,\n    b\n)", "f(\n    a,\n    b,\n    x\n)",
                s -> s.calls("f").get(0).addArgument("x"));

        call("comment next to kept argument survives", "f(a /* x */, b)", "f(a /* x */)",
                s -> s.calls("f").get(0).removeArgument(1));
        call("nested calls are both edited", "calc(calc(1, 2), 3)", "calc(calc(1, 2, 0), 3, 0)",
                s -> s.calls("calc").forEach(c -> c.addArgument("0")));
        call("nested calls: rename and add", "calc(calc(1), 2)", "g(g(1, 0), 2, 0)",
                s -> s.calls("calc").forEach(c -> c.rename("g").addArgument("0")));
        call("nested call as first argument with insert before it", "f(g(1))", "f(x, h(1))",
                s -> {
                    s.calls("f").get(0).addArgument(0, "x");
                    s.calls("g").get(0).rename("h");
                });
        // 実ファイルで見つかった不具合: 消される引数の中に別の編集があっても、登録順に関係なく通る
        call("edits inside a removed argument are dropped (inner call)", "f(g(1), 2)", "f(2)",
                s -> {
                    s.calls("f").get(0).removeArgument(0);
                    s.calls("g").get(0).rename("h").addArgument("9").removeArgument(0);
                });
        call("edits inside a removed last argument are dropped", "f(1, g(2))", "f(1)",
                s -> {
                    s.calls("g").get(0).addArgument("9");
                    s.calls("f").get(0).removeArgument(1);
                });
        call("remove all + add on nested calls", "f(g(1), h(2, 3))", "f(0)",
                s -> s.calls().forEach(c -> {
                    for (int i = 0; i < c.argumentCount(); i++) {
                        c.removeArgument(i);
                    }
                    c.addArgument(0, "0");
                }));
        call("comma inside lambda is not a separator", "f((a, b) -> a, m)", "f((a, b) -> a)",
                s -> s.calls("f").get(0).removeArgument(1));
        call("chained calls are renamed", "o.calc(1).calc(2)", "o.g(1).g(2)",
                s -> s.calls("calc").forEach(c -> c.rename("g")));
        call("new: remove argument", "new Foo(1, 2)", "new Foo(2)",
                s -> s.creations("Foo").get(0).removeArgument(0));
        call("new with generics: add argument", "new Foo<String>()", "new Foo<String>(1)",
                s -> s.creations("Foo").get(0).addArgument("1"));

        JavaSource one = JavaSource.parse(wrap("f(a, b)"));
        eq("argumentCount", "2", String.valueOf(one.calls("f").get(0).argumentCount()));
        eq("call text", "f(a, b)", one.calls("f").get(0).text());
        throwsEx("removeArgument out of range", IndexOutOfBoundsException.class,
                () -> one.calls("f").get(0).removeArgument(2));
        throwsEx("addArgument out of range", IndexOutOfBoundsException.class,
                () -> one.calls("f").get(0).addArgument(3, "x"));
        eq("same object is returned for the same call", "true",
                String.valueOf(one.calls("f").get(0) == one.calls().get(0)));
    }

    // ---------------------------------------------------------------- 宣言の名前と仮引数

    private static void methodSignatures() {
        String src = "class A {\n"
                + "    /** doc */\n"
                + "    public int calc(int a, int b) {\n"
                + "        return a + b;\n"
                + "    }\n"
                + "}\n";
        edit("rename + add + remove parameter", src,
                src.replace("calc(int a, int b)", "compute(int scale, int b)"),
                s -> s.methods("calc").get(0).rename("compute").addParameter(1, "int scale").removeParameter(0));
        edit("add parameter at end", src, src.replace("(int a, int b)", "(int a, int b, int c)"),
                s -> s.methods("calc").get(0).addParameter("int c"));

        edit("comma inside generic type is not a separator",
                "class A { void f(Map<String, Integer> m, int x) {} }",
                "class A { void f(Map<String, Integer> m) {} }",
                s -> s.methods("f").get(0).removeParameter(1));
        edit("varargs parameter stays",
                "class A { void f(int a, String... xs) {} }",
                "class A { void f(String... xs) {} }",
                s -> s.methods("f").get(0).removeParameter(0));
        edit("interface method",
                "interface I {\n    int calc(int a);\n}\n",
                "interface I {\n    int calc(int a, int b);\n}\n",
                s -> s.methods("calc").get(0).addParameter("int b"));
        edit("constructor",
                "class Foo {\n    Foo(int a) {}\n}\n",
                "class Foo {\n    Foo(String s, int a) {}\n}\n",
                s -> s.constructors("Foo").get(0).addParameter(0, "String s"));
        edit("generic method",
                "class A { <T> T id(T t) { return t; } }",
                "class A { <T> T same(T t, int n) { return t; } }",
                s -> s.methods("id").get(0).rename("same").addParameter("int n"));

        String two = "class A {\n"
                + "    void calc(int a) {}\n"
                + "    void calc(int a, int b) {}\n"
                + "}\n"
                + "class B {\n"
                + "    void calc(int a) {}\n"
                + "}\n";
        edit("filter by enclosing class", two,
                two.replace("class B {\n    void calc(int a) {}", "class B {\n    void run(int a) {}"),
                s -> s.methods("calc").stream()
                        .filter(m -> m.enclosingClassName().equals("B"))
                        .forEach(m -> m.rename("run")));
        edit("filter by parameter count", two,
                two.replace("void calc(int a, int b) {}", "void calc(int a) {}"),
                s -> s.methods("calc").stream()
                        .filter(m -> m.parameterCount() == 2)
                        .forEach(m -> m.removeParameter(1)));

        throwsEx("rename constructor is rejected", UnsupportedOperationException.class,
                () -> JavaSource.parse("class Foo { Foo() {} }").constructors("Foo").get(0).rename("Bar"));
    }

    // ---------------------------------------------------------------- 本体

    private static void bodies() {
        String src = "class A {\n"
                + "    int calc(int a, int b) {\n"
                + "        // first\n"
                + "        int r = a + b; // tail\n"
                + "        return r; // last\n"
                + "    }\n"
                + "}\n";
        edit("insertAtStart", src,
                src.replace("        // first\n        int r", "        // first\n        log(\"enter\");\n        int r"),
                s -> s.methods("calc").get(0).insertAtStart("log(\"enter\");"));
        edit("insertAtEnd goes after trailing comment", src,
                src.replace("return r; // last\n", "return r; // last\n        done();\n"),
                s -> s.methods("calc").get(0).insertAtEnd("done();"));
        edit("insertAtStart twice keeps call order + insertAtEnd", src,
                src.replace("        int r = a + b; // tail", "        one();\n        two();\n        int r = a + b; // tail")
                        .replace("return r; // last\n", "return r; // last\n        three();\n"),
                s -> s.methods("calc").get(0).insertAtStart("one();").insertAtStart("two();").insertAtEnd("three();"));
        edit("multi-line statement is indented", src,
                src.replace("        int r = a + b; // tail",
                        "        if (a > 0) {\n            b++;\n        }\n        int r = a + b; // tail"),
                s -> s.methods("calc").get(0).insertAtStart("if (a > 0) {\n    b++;\n}"));

        edit("one-line body: start", "class A {\n    int one() { return 1; }\n}\n",
                "class A {\n    int one() { x++; return 1; }\n}\n",
                s -> s.methods("one").get(0).insertAtStart("x++;"));
        edit("one-line body: end", "class A {\n    void one() { a(); }\n}\n",
                "class A {\n    void one() { a(); b(); }\n}\n",
                s -> s.methods("one").get(0).insertAtEnd("b();"));

        edit("empty body {}", "class A {\n    void e() {}\n}\n",
                "class A {\n    void e() {\n        x++;\n    }\n}\n",
                s -> s.methods("e").get(0).insertAtStart("x++;"));
        edit("empty body { }", "class A {\n    void e() { }\n}\n",
                "class A {\n    void e() {\n        x++;\n    }\n}\n",
                s -> s.methods("e").get(0).insertAtEnd("x++;"));
        edit("empty body on two lines", "class A {\n    void e() {\n    }\n}\n",
                "class A {\n    void e() {\n        x++;\n        y++;\n    }\n}\n",
                s -> s.methods("e").get(0).insertAtStart("x++;").insertAtEnd("y++;"));
        edit("empty body, 2-space file", "class A {\n  int v;\n  void e() {}\n}\n",
                "class A {\n  int v;\n  void e() {\n    x++;\n  }\n}\n",
                s -> s.methods("e").get(0).insertAtStart("x++;"));

        edit("tab indent", "class A {\n\tvoid f() {\n\t\tg();\n\t}\n}\n",
                "class A {\n\tvoid f() {\n\t\th();\n\t\tg();\n\t}\n}\n",
                s -> s.methods("f").get(0).insertAtStart("h();"));
        edit("tab indent, empty body", "class A {\n\tvoid f() {}\n}\n",
                "class A {\n\tvoid f() {\n\t\th();\n\t}\n}\n",
                s -> s.methods("f").get(0).insertAtStart("h();"));
        edit("CRLF is kept", "class A {\r\n    void f() {\r\n        g();\r\n    }\r\n}\r\n",
                "class A {\r\n    void f() {\r\n        h();\r\n        g();\r\n        i();\r\n    }\r\n}\r\n",
                s -> s.methods("f").get(0).insertAtStart("h();").insertAtEnd("i();"));

        edit("insertAtStart before a renamed call", "class A {\n    void f() {\n        calc(1);\n    }\n}\n",
                "class A {\n    void f() {\n        h();\n        g(1);\n    }\n}\n",
                s -> {
                    s.methods("f").get(0).insertAtStart("h();");
                    s.calls("calc").get(0).rename("g");
                });

        edit("replaceBody", src,
                "class A {\n    int calc(int a, int b) { return 0; }\n}\n",
                s -> s.methods("calc").get(0).replaceBody("{ return 0; }"));

        throwsEx("replaceBody after insert is rejected", IllegalStateException.class,
                () -> JavaSource.parse(src).methods("calc").get(0).insertAtStart("a();").replaceBody("{}"));
        throwsEx("insert after replaceBody is rejected", IllegalStateException.class,
                () -> JavaSource.parse(src).methods("calc").get(0).replaceBody("{}").insertAtEnd("a();"));
        throwsEx("insert into bodiless method is rejected", IllegalStateException.class,
                () -> JavaSource.parse("interface I { void f(); }").methods("f").get(0).insertAtStart("a();"));
        eq("hasBody", "false",
                String.valueOf(JavaSource.parse("interface I { void f(); }").methods("f").get(0).hasBody()));
    }

    // ---------------------------------------------------------------- 削除

    private static void removal() {
        String src = "class A {\n"
                + "    int x; // keep\n"
                + "\n"
                + "    /** doc */\n"
                + "    @Deprecated\n"
                + "    public int calc(int a, int b) {\n"
                + "        return a + b;\n"
                + "    }\n"
                + "\n"
                + "    void other() {}\n"
                + "}\n";
        edit("remove method with Javadoc, keep previous line comment", src,
                "class A {\n    int x; // keep\n\n    void other() {}\n}\n",
                s -> s.methods("calc").get(0).remove());
        edit("remove last method", src,
                src.replace("\n\n    void other() {}", ""),
                s -> s.methods("other").get(0).remove());
        edit("remove both methods", src, "class A {\n    int x; // keep\n}\n",
                s -> s.methods().forEach(MethodEdit::remove));
        edit("remove interface method", "interface I {\n    void a();\n    void b();\n}\n",
                "interface I {\n    void b();\n}\n",
                s -> s.methods("a").get(0).remove());
        edit("edits inside a removed method are dropped", src,
                "class A {\n    int x; // keep\n\n    void other() {}\n}\n",
                s -> {
                    MethodEdit m = s.methods("calc").get(0);
                    m.rename("zzz").addParameter("int c").insertAtStart("q();");
                    m.remove();
                });
    }

    // ---------------------------------------------------------------- 検証

    private static void validation() {
        JavaSource bad = JavaSource.parse("class A { void f(int a) {} }");
        bad.methods("f").get(0).addParameter(0, "int");
        throwsEx("broken fragment is reported by text()", RewriteException.class, bad::text);

        JavaSource good = JavaSource.parse("class A { void f(int a) {} }");
        good.methods("f").get(0).addParameter(0, "int b");
        eq("text() can be called twice", good.text(), good.text());
        eq("valid edit result", "class A { void f(int b, int a) {} }", good.text());
    }

    // ---------------------------------------------------------------- 道具

    private static String wrap(String expression) {
        return "class A { void t() { " + expression + "; } }";
    }

    private static void call(String name, String before, String after, Consumer<JavaSource> edits) {
        edit(name, wrap(before), wrap(after), edits);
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

    // ---------------------------------------------------------------- フィールド

    private static void fields() {
        String src = "class A {\n    int x; // keep\n    private static final int MAX = 1, MIN = 0;\n\n    void m() {\n        int local;\n    }\n}\n";
        JavaSource s = JavaSource.parse(src);
        eq("fields() count (locals are not fields)", "2", String.valueOf(s.fields().size()));
        eq("field names", "[MAX, MIN]", s.fields("MIN").get(0).names().toString());
        eq("field text", "int MAX = 1, MIN = 0;", s.fields("MAX").get(0).text());
        eq("field line", "3", String.valueOf(s.fields("MAX").get(0).line()));
        eq("field enclosing class", "A", s.fields("x").get(0).enclosingClassName());
        eq("fields(name) no match", "0", String.valueOf(s.fields("local").size()));
        eq("interface constant is a field", "[K]",
                JavaSource.parse("interface I { int K = 1; }").fields().get(0).names().toString());
        edit("remove field with modifiers", src,
                "class A {\n    int x; // keep\n\n    void m() {\n        int local;\n    }\n}\n",
                x -> x.fields("MAX").get(0).remove());
    }

    // ---------------------------------------------------------------- コピー

    private static void copying() {
        String old = "import java.util.List;\n"
                + "\n"
                + "class A {\n"
                + "    int x; // keep\n"
                + "    private int total = 0; // sum\n"
                + "\n"
                + "    // helper\n"
                + "    /** doc */\n"
                + "    @Deprecated\n"
                + "    public int calc(int a, int b) {\n"
                + "        // inner\n"
                + "        return a + b;\n"
                + "    }\n"
                + "\n"
                + "    int calc(String s) { return 0; }\n"
                + "}\n";
        copy("method with comment, Javadoc, annotation", old,
                "import java.io.File;\n\nclass A {\n    void other() {}\n}\n",
                "import java.io.File;\n\nclass A {\n    void other() {}\n\n    // helper\n    /** doc */\n    @Deprecated\n"
                        + "    public int calc(int a, int b) {\n        // inner\n        return a + b;\n    }\n}\n",
                (a, b) -> eq("copy returns true", "true", String.valueOf(b.copy(a.methods("calc").get(0)))));
        String has = "class A {\n    public int calc(int p, int q) { return 1; }\n}\n";
        copy("skip: same name and parameter types", old, has, has,
                (a, b) -> eq("copy returns false", "false", String.valueOf(b.copy(a.methods("calc").get(0)))));
        copy("overload is a different method", old, has,
                "class A {\n    public int calc(int p, int q) { return 1; }\n\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> a.methods("calc").forEach(b::copy));
        copy("skip ignores spaces in types", "class A {\n    void f(Map<String, Integer> m) {}\n}\n",
                "class A {\n    void f(Map<String,Integer> x) { }\n}\n", "class A {\n    void f(Map<String,Integer> x) { }\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("same method twice", old, "class A {\n}\n", "class A {\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> {
                    b.copy(a.methods("calc").get(1));
                    eq("second copy returns false", "false", String.valueOf(b.copy(a.methods("calc").get(1))));
                });

        copy("field after the last field, no blank line", old, "class A {\n    int a; // note\n\n    void m() {}\n}\n",
                "class A {\n    int a; // note\n    private int total = 0;\n\n    void m() {}\n}\n",
                (a, b) -> b.copy(a.fields("total").get(0)));
        copy("field into a class without fields", old, "class A {\n    void m() {}\n}\n",
                "class A {\n    private int total = 0;\n\n    void m() {}\n}\n",
                (a, b) -> b.copy(a.fields("total").get(0)));
        copy("skip: field name exists", old, "class A {\n    long total;\n}\n", "class A {\n    long total;\n}\n",
                (a, b) -> eq("field copy returns false", "false", String.valueOf(b.copy(a.fields("total").get(0)))));
        copy("skip: one of several names exists", "class A {\n    int p, q;\n}\n", "class A {\n    int q;\n}\n",
                "class A {\n    int q;\n}\n", (a, b) -> b.copy(a.fields("p").get(0)));
        copy("two fields and two methods into an empty class", old, "class A {}\n",
                "class A {\n    int x;\n    private int total = 0;\n\n    // helper\n    /** doc */\n    @Deprecated\n"
                        + "    public int calc(int a, int b) {\n        // inner\n        return a + b;\n    }\n\n"
                        + "    int calc(String s) { return 0; }\n}\n",
                (a, b) -> {
                    a.methods().forEach(b::copy);
                    a.fields().forEach(b::copy);
                });
        copy("empty class on two lines", old, "class A {\n}\n", "class A {\n    int x;\n}\n",
                (a, b) -> b.copy(a.fields("x").get(0)));
        copy("class with { } on one line", old, "class A { }\n", "class A {\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> b.copy(a.methods("calc").get(1)));
        copy("one-line class with a member", old, "class A { int v; }\n",
                "class A { int v;\n\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> b.copy(a.methods("calc").get(1)));

        copy("nested class, 4 spaces to 2 spaces",
                "class Outer {\n    static class Inner {\n        void f() {\n            g();\n        }\n    }\n}\n",
                "class Outer {\n  static class Inner {\n    int v;\n  }\n}\n",
                "class Outer {\n  static class Inner {\n    int v;\n\n    void f() {\n      g();\n    }\n  }\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("method after a nested class goes to the outer class",
                "class Outer {\n    void f() {}\n}\n",
                "class Outer {\n    class Inner {\n        void f() {}\n    }\n}\n",
                "class Outer {\n    class Inner {\n        void f() {}\n    }\n\n    void f() {}\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("tabs to spaces", "class A {\n\t/**\n\t * doc\n\t */\n\tvoid f() {\n\t\tif (a) {\n\t\t\tg();\n\t\t}\n\t}\n}\n",
                "class A {\n    int v;\n}\n",
                "class A {\n    int v;\n\n    /**\n     * doc\n     */\n    void f() {\n        if (a) {\n            g();\n        }\n    }\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("spaces to tabs", "class A {\n    /**\n     * doc\n     */\n    void f() {\n        g();\n    }\n}\n",
                "class A {\n\tint v;\n}\n", "class A {\n\tint v;\n\n\t/**\n\t * doc\n\t */\n\tvoid f() {\n\t\tg();\n\t}\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("LF to CRLF", "class A {\n    void f() {\n\n        g();\n    }\n}\n", "class A {\r\n    int v;\r\n}\r\n",
                "class A {\r\n    int v;\r\n\r\n    void f() {\r\n\r\n        g();\r\n    }\r\n}\r\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("CRLF to LF", "class A {\r\n    void f() {\r\n        g();\r\n    }\r\n}\r\n", "class A {\n    int v;\n}\n",
                "class A {\n    int v;\n\n    void f() {\n        g();\n    }\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));

        copy("comment separated by a blank line is not copied",
                "class A {\n    int x; // tail\n    // far\n\n    // near\n    void f() {}\n}\n", "class A {\n    int v;\n}\n",
                "class A {\n    int v;\n\n    // near\n    void f() {}\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));
        copy("trailing comment of the previous line is not copied",
                "class A {\n    int x; // tail\n    void f() {}\n}\n", "class A {\n    int v;\n}\n",
                "class A {\n    int v;\n\n    void f() {}\n}\n",
                (a, b) -> b.copy(a.methods("f").get(0)));

        String ctor = "class A {\n    A(int x) {\n        this.x = x;\n    }\n}\n";
        copy("constructor", ctor, "class A {\n    A() {}\n}\n",
                "class A {\n    A() {}\n\n    A(int x) {\n        this.x = x;\n    }\n}\n",
                (a, b) -> b.copy(a.constructors().get(0)));
        copy("skip: constructor with the same parameter types", ctor, "class A {\n    A(int y) {}\n}\n",
                "class A {\n    A(int y) {}\n}\n", (a, b) -> b.copy(a.constructors().get(0)));
        copy("named class: constructor is renamed", ctor, "class A {\n}\n\nclass B {\n}\n",
                "class A {\n}\n\nclass B {\n    B(int x) {\n        this.x = x;\n    }\n}\n",
                (a, b) -> b.copy(a.constructors().get(0), "B"));
        copy("named nested class", old, "class P {\n    class Q {\n    }\n}\n",
                "class P {\n    class Q {\n        int x;\n\n        int calc(String s) { return 0; }\n    }\n}\n",
                (a, b) -> {
                    b.copy(a.methods("calc").get(1), "P.Q");
                    b.copy(a.fields("x").get(0), "P.Q");
                });
        throwsEx("no class with that name", IllegalArgumentException.class,
                () -> JavaSource.parse("class B {}").copy(JavaSource.parse(old).methods("calc").get(0)));
        throwsEx("no class with the given name", IllegalArgumentException.class,
                () -> JavaSource.parse("class A {}").copy(JavaSource.parse(old).fields("x").get(0), "Z"));
        throwsEx("member of an anonymous class", IllegalArgumentException.class,
                () -> JavaSource.parse("class A {}").copy(JavaSource.parse(
                        "class A {\n    Object o = new Object() {\n        void f() {}\n    };\n}\n").methods("f").get(0)));

        copy("enum with constants only", old, "enum A {\n    X, Y\n}\n",
                "enum A {\n    X, Y;\n\n    int x;\n\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> {
                    b.copy(a.fields("x").get(0), "A");
                    b.copy(a.methods("calc").get(1), "A");
                });
        copy("enum with members", old, "enum A {\n    X;\n\n    void m() {}\n}\n",
                "enum A {\n    X;\n\n    int x;\n\n    void m() {}\n\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> {
                    b.copy(a.methods("calc").get(1));
                    b.copy(a.fields("x").get(0));
                });
        copy("interface methods", "interface I {\n    /** doc */\n    void f();\n\n    default int g() {\n        return 1;\n    }\n}\n",
                "interface I {\n    void f();\n}\n",
                "interface I {\n    void f();\n\n    default int g() {\n        return 1;\n    }\n}\n",
                (a, b) -> a.methods().forEach(b::copy));
        copy("record", old, "record A(int v) {\n}\n", "record A(int v) {\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> b.copy(a.methods("calc").get(1)));

        copy("with other edits on the destination", old,
                "class A {\n    int calc(String t) { return 9; }\n\n    void m() {}\n}\n",
                "class A {\n    int compute(String t) { return 9; }\n\n    void m() {}\n\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> {
                    b.methods("calc").get(0).rename("compute");
                    b.copy(a.methods("calc").get(1));
                });
        copy("removed member does not count; position survives the removal", old,
                "class A {\n    void m() {}\n\n    int calc(String t) { return 9; }\n}\n",
                "class A {\n    void m() {}\n\n    int calc(String s) { return 0; }\n}\n",
                (a, b) -> {
                    b.methods("calc").get(0).remove();
                    b.copy(a.methods("calc").get(1));
                });
        throwsEx("result that is not Java", RewriteException.class, () -> {
            JavaSource b = JavaSource.parse("interface A {\n}\n");
            b.copy(JavaSource.parse(ctor).constructors().get(0));
            b.text();
        });
        JavaSource same = JavaSource.parse(has);
        same.copy(JavaSource.parse(old).methods("calc").get(0));
        eq("skipped copy leaves the text identical", "true", String.valueOf(same.text() == has || same.text().equals(has)));
        eq("List import is not added", "false", String.valueOf(copied(old, "class A {\n}\n").contains("import")));
    }

    private static String copied(String from, String to) {
        JavaSource b = JavaSource.parse(to);
        JavaSource.parse(from).methods().forEach(b::copy);
        return b.text();
    }

    private static void copyingInOrder() {
        String from = "class A {\n    int a;\n\n    void m1() {}\n\n    /** doc */\n    void m2() {}\n\n    void m3() {}\n}\n";
        copy("in order: after the member that comes before it in the source", from,
                "class A {\n    int a;\n\n    void m1() {}\n\n    void m3() {}\n}\n", from,
                (a, b) -> eq("copyInOrder returns true", "true", String.valueOf(b.copyInOrder(a.methods("m2").get(0)))));
        copy("in order: the plain copy goes to the end", from,
                "class A {\n    int a;\n\n    void m1() {}\n\n    void m3() {}\n}\n",
                "class A {\n    int a;\n\n    void m1() {}\n\n    void m3() {}\n\n    /** doc */\n    void m2() {}\n}\n",
                (a, b) -> b.copy(a.methods("m2").get(0)));
        copy("in order: already there", from, from, from,
                (a, b) -> eq("copyInOrder returns false", "false", String.valueOf(b.copyInOrder(a.methods("m2").get(0)))));
        copy("in order: nothing before it, so before the member that follows", from,
                "class A {\n    // about m3\n    void m3() {}\n}\n",
                "class A {\n    /** doc */\n    void m2() {}\n\n    // about m3\n    void m3() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("m2").get(0)));
        copy("in order: no neighbour in the destination, so the usual place", from,
                "class A {\n    void other() {}\n}\n",
                "class A {\n    void other() {}\n\n    /** doc */\n    void m2() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("m2").get(0)));
        copy("in order: two in a row, called in the other order", from,
                "class A {\n    int a;\n\n    void m1() {}\n\n    void last() {}\n}\n",
                "class A {\n    int a;\n\n    void m1() {}\n\n    /** doc */\n    void m2() {}\n\n    void m3() {}\n\n    void last() {}\n}\n",
                (a, b) -> {
                    b.copyInOrder(a.methods("m3").get(0));
                    b.copyInOrder(a.methods("m2").get(0));
                });
        copy("in order: the nearest one that exists is used", from,
                "class A {\n    int a;\n\n    void x() {}\n}\n",
                "class A {\n    int a;\n\n    void m3() {}\n\n    void x() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("m3").get(0)));
        copy("in order: together with a plain copy at the same place", from,
                "class A {\n    void m1() {}\n}\n",
                "class A {\n    void m1() {}\n\n    /** doc */\n    void m2() {}\n\n    void m3() {}\n}\n",
                (a, b) -> {
                    b.copy(a.methods("m3").get(0));
                    b.copyInOrder(a.methods("m2").get(0));
                });
        copy("in order: a removed member is not a neighbour", from,
                "class A {\n    void m1() {}\n\n    void m3() {}\n}\n",
                "class A {\n\n    /** doc */\n    void m2() {}\n\n    void m3() {}\n}\n", // 先頭の空行は remove() が残すもの
                (a, b) -> {
                    b.methods("m1").get(0).remove();
                    b.copyInOrder(a.methods("m2").get(0));
                });

        // コピー先の並びがコピー元と違うとき: 前の 3 つまでを見て、そのどれよりも後ろに入れる
        String five = "class A {\n    void a() {}\n\n    void b() {}\n\n    void c() {}\n\n    void d() {}\n\n    void x() {}\n\n    void y() {}\n\n    void z() {}\n}\n";
        copy("in order: after all of the three before it, not just the nearest", five,
                "class A {\n    void b() {}\n\n    void d() {}\n\n    void c() {}\n}\n",
                "class A {\n    void b() {}\n\n    void d() {}\n\n    void c() {}\n\n    void x() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("x").get(0)));
        copy("in order: the nearest is first in the destination, the others decide", five,
                "class A {\n    void d() {}\n\n    void b() {}\n\n    void c() {}\n\n    void other() {}\n}\n",
                "class A {\n    void d() {}\n\n    void b() {}\n\n    void c() {}\n\n    void x() {}\n\n    void other() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("x").get(0)));
        copy("in order: only three are looked at", five,
                "class A {\n    void b() {}\n\n    void c() {}\n\n    void d() {}\n\n    void a() {}\n}\n",
                "class A {\n    void b() {}\n\n    void c() {}\n\n    void d() {}\n\n    void x() {}\n\n    void a() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("x").get(0)));
        copy("in order: the three are the nearest ones that exist in the destination", five,
                "class A {\n    void c() {}\n\n    void a() {}\n}\n",
                "class A {\n    void c() {}\n\n    void a() {}\n\n    void x() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("x").get(0)));
        copy("in order: nothing before it, so before all of the three that follow", five,
                "class A {\n    void d() {}\n\n    void b() {}\n\n    void c() {}\n}\n",
                "class A {\n    void a() {}\n\n    void d() {}\n\n    void b() {}\n\n    void c() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("a").get(0)));

        String fields = "class A {\n    int a;\n    int b; // note\n    int c;\n\n    A() {}\n\n    void m() {}\n}\n";
        copy("in order: a field between fields, no blank line", fields,
                "class A {\n    int a;\n    int c;\n\n    A() {}\n}\n",
                "class A {\n    int a;\n    int b;\n    int c;\n\n    A() {}\n}\n",
                (a, b) -> b.copyInOrder(a.fields("b").get(0)));
        copy("in order: a field before the first field", fields,
                "class A {\n    int b;\n}\n", "class A {\n    int a;\n    int b;\n}\n",
                (a, b) -> b.copyInOrder(a.fields("a").get(0)));
        copy("in order: a field after a method gets a blank line", "class A {\n    void m() {}\n\n    int z;\n}\n",
                "class A {\n    void m() {}\n}\n", "class A {\n    void m() {}\n\n    int z;\n}\n",
                (a, b) -> b.copyInOrder(a.fields("z").get(0)));
        copy("in order: a constructor after the fields", fields,
                "class A {\n    int a;\n    int c;\n\n    void m() {}\n}\n",
                "class A {\n    int a;\n    int c;\n\n    A() {}\n\n    void m() {}\n}\n",
                (a, b) -> b.copyInOrder(a.constructors("A").get(0)));
        copy("in order: field already there", fields, "class A {\n    int b;\n}\n", "class A {\n    int b;\n}\n",
                (a, b) -> eq("copyInOrder(field) returns false", "false", String.valueOf(b.copyInOrder(a.fields("b").get(0)))));

        copy("in order: into a class given by name, constructor renamed",
                "class A {\n    void m1() {}\n\n    A(int x) {}\n\n    void m3() {}\n}\n",
                "class Outer {\n    static class B {\n        void m1() {}\n\n        void m3() {}\n    }\n}\n",
                "class Outer {\n    static class B {\n        void m1() {}\n\n        B(int x) {}\n\n        void m3() {}\n    }\n}\n",
                (a, b) -> b.copyInOrder(a.constructors("A").get(0), "Outer.B"));
        copy("in order: tabs and CRLF of the destination", from,
                "class A {\r\n\tvoid m1() {}\r\n\r\n\tvoid m3() {}\r\n}\r\n",
                "class A {\r\n\tvoid m1() {}\r\n\r\n\t/** doc */\r\n\tvoid m2() {}\r\n\r\n\tvoid m3() {}\r\n}\r\n",
                (a, b) -> b.copyInOrder(a.methods("m2").get(0)));
        copy("in order: the member before it ends with a line comment", from,
                "class A {\n    void m1() {} // one\n    void m3() {}\n}\n",
                "class A {\n    void m1() {} // one\n\n    /** doc */\n    void m2() {}\n    void m3() {}\n}\n",
                (a, b) -> b.copyInOrder(a.methods("m2").get(0)));
    }

    private static void copy(String name, String from, String to, String expected,
                             BiConsumer<JavaSource, JavaSource> action) {
        String actual;
        try {
            JavaSource a = JavaSource.parse(from);
            JavaSource b = JavaSource.parse(to);
            action.accept(a, b);
            actual = a.text().equals(from) ? b.text() : "SOURCE CHANGED";
        } catch (RuntimeException e) {
            actual = "EXCEPTION: " + e;
        }
        eq(name, expected, actual);
    }

    // ---------------------------------------------------------------- ノード

    private static Node stmt(JavaSource s, String start) {
        return s.findAll(JavaParser.BlockStatementContext.class, n -> n.text().startsWith(start)).get(0);
    }

    private static void nodes() {
        String src = "class A {\n    int run(int a, int b) {\n        int total = a + b; // sum\n        if (total > 0) {\n"
                + "            log(total);\n        }\n\n        // done\n        return total;\n    }\n\n"
                + "    void other() {\n        log(1);\n    }\n}\n";
        JavaSource s = JavaSource.parse(src);
        MethodEdit run = s.methods("run").get(0);
        eq("statements in a method, nested ones too", "4", String.valueOf(run.statements().size()));
        eq("statement text", "int total = a + b;", run.statements().get(0).text());
        eq("statement text keeps inner layout", "if (total > 0) {\n            log(total);\n        }",
                run.statements().get(1).text());
        eq("statement line", "5", String.valueOf(run.statements().get(2).line()));
        eq("findAll in the whole file", "5", String.valueOf(s.findAll(JavaParser.BlockStatementContext.class).size()));
        eq("findAll in one method", "1", String.valueOf(run.findAll(JavaParser.MethodCallContext.class).size()));
        eq("findAll with a condition", "1", String.valueOf(
                s.findAll(JavaParser.ExpressionContext.class, n -> n.text().equals("a + b")).size()));
        Node sum = s.findAll(JavaParser.ExpressionContext.class, n -> n.text().equals("a + b")).get(0);
        eq("ancestor", "true", String.valueOf(sum.ancestor(JavaParser.MethodDeclarationContext.class) == run.node()));
        eq("ancestor that does not exist", "true", String.valueOf(sum.ancestor(JavaParser.LambdaExpressionContext.class) == null));
        eq("same node, same object", "true", String.valueOf(s.node(sum.context()) == sum));
        eq("is", "true", String.valueOf(sum.is(JavaParser.ExpressionContext.class) && !sum.is(JavaParser.StatementContext.class)));
        eq("parent and children", "true", String.valueOf(sum.parent().children().contains(sum)));
        eq("findAll does not include itself", "0", String.valueOf(
                stmt(s, "return").findAll(JavaParser.BlockStatementContext.class).size()));
        eq("statements of a node", "1", String.valueOf(stmt(s, "if").statements().size()));
        eq("call to node to statement", "log(1);",
                s.calls("log").get(1).node().ancestor(JavaParser.BlockStatementContext.class).text());
        eq("no edits: same string", "true", String.valueOf(s.text() == src));
        throwsEx("node of another source", IllegalArgumentException.class,
                () -> JavaSource.parse(src).node(sum.context()));

        String callSrc = "class A {\n    A() {\n        this(1);\n    }\n\n    void f() {\n        obj.bar(2).baz();\n"
                + "        Object o = new C(3);\n    }\n}\n";
        JavaSource cs = JavaSource.parse(callSrc);
        eq("call: the name of a method call found by kind", "this bar baz",
                cs.findAll(JavaParser.MethodCallContext.class).stream().map(n -> n.call().name())
                        .collect(java.util.stream.Collectors.joining(" ")));
        eq("call: the same object as calls()", "true", String.valueOf(
                cs.calls("bar").get(0).node().call() == cs.calls("bar").get(0)));
        eq("call: a creation found by kind", "C true", cs.findAll(JavaParser.CreatorContext.class).get(0).call().name()
                + " " + cs.findAll(JavaParser.CreatorContext.class).get(0).call().isCreation());
        eq("call: null for a statement that holds a call", "true", String.valueOf(stmt(cs, "obj").call() == null));
        eq("call: null for the expression around a call", "true", String.valueOf(
                cs.findAll(JavaParser.MethodCallExpressionContext.class).get(0).call() == null));
        edit("call: edit the call found by kind", callSrc, callSrc.replace("bar(2)", "bar2(2, x)"),
                x -> x.findAll(JavaParser.MethodCallContext.class, n -> n.call().name().equals("bar")).get(0)
                        .call().rename("bar2").addArgument("x"));

        edit("replace an expression", src, src.replace("a + b", "a - b"),
                x -> x.findAll(JavaParser.ExpressionContext.class, n -> n.text().equals("a + b")).get(0).replace("a - b"));
        edit("replace a statement", src, src.replace("return total;", "return total * 2;"),
                x -> stmt(x, "return").replace("return total * 2;"));
        edit("replace with several lines", src,
                src.replace("if (total > 0) {\n            log(total);\n        }",
                        "if (total >= 0) {\n            flush();\n        }"),
                x -> stmt(x, "if").replace("if (total >= 0) {\n    flush();\n}"));
        edit("replace with the edited original text keeps the indent", src, src.replace("log(total)", "trace(total)"),
                x -> stmt(x, "if").replace(stmt(x, "if").text().replace("log", "trace")));
        edit("insert the original text of another statement", src,
                src.replace("        return total;", "        if (total > 0) {\n            log(total);\n        }\n        return total;"),
                x -> stmt(x, "return").insertBefore(stmt(x, "if").text()));
        String mixed = "class A {\n    \tvoid f() {\n    \t\tif (a) {\n\t\t\tg();\n    \t\t}\n    \t}\n}\n";
        edit("original text in a file that mixes tabs and spaces", mixed, mixed.replace("g()", "h()"),
                x -> stmt(x, "if").replace(stmt(x, "if").text().replace("g", "h")));
        String col0 = "class A {\n    void f() {\n        if (a) {\n//          old();\n            g();\n        }\n    }\n}\n";
        edit("original text with a comment at column 0", col0, col0.replace("g()", "h()"),
                x -> stmt(x, "if").replace(stmt(x, "if").text().replace("g", "h")));
        edit("replace twice: the last one", src, src.replace("return total;", "return 2;"),
                x -> stmt(x, "return").replace("return 1;").replace("return 2;"));
        edit("replace, tabs and CRLF", "class A {\r\n\tvoid f() {\r\n\t\tg();\r\n\t}\r\n}\r\n",
                "class A {\r\n\tvoid f() {\r\n\t\tif (a) {\r\n\t\t\th();\r\n\t\t}\r\n\t}\r\n}\r\n",
                x -> stmt(x, "g").replace("if (a) {\n\th();\n}"));

        edit("remove a statement with its line", src, src.replace("            log(total);\n", ""),
                x -> stmt(x, "log(total)").remove());
        edit("remove keeps the comment at the end of the line", src,
                src.replace("int total = a + b; // sum", "// sum"), x -> stmt(x, "int total").remove());
        edit("remove keeps the blank line and the comment above", src, src.replace("        return total;\n", ""),
                x -> stmt(x, "return").remove());
        edit("remove wins over replace", src, src.replace("        return total;\n", ""),
                x -> {
                    stmt(x, "return").replace("return 1;");
                    stmt(x, "return").remove();
                });
        edit("remove two neighbours", "class A {\n    void f() {\n        a();\n\n        b();\n        c();\n        d();\n    }\n}\n",
                "class A {\n    void f() {\n        a();\n\n        d();\n    }\n}\n",
                x -> {
                    stmt(x, "b").remove();
                    stmt(x, "c").remove();
                });
        edit("remove in the middle of a line", "class A {\n    void f() { a(); b(); }\n}\n",
                "class A {\n    void f() { b(); }\n}\n", x -> stmt(x, "a").remove());
        edit("remove the last one in a line", "class A {\n    void f() { a(); b(); }\n}\n",
                "class A {\n    void f() { a(); }\n}\n", x -> stmt(x, "b").remove());
        edit("remove the statement that holds a call", src, src.replace("        log(1);\n", ""),
                x -> x.calls("log").get(1).node().ancestor(JavaParser.BlockStatementContext.class).remove());

        edit("insert before and after, on new lines", src,
                src.replace("        return total;", "        log(a);\n        log(b);\n        return total;")
                        .replace("// sum\n", "// sum\n        check();\n        if (x) {\n            y();\n        }\n"),
                x -> {
                    stmt(x, "return").insertBefore("log(a);").insertBefore("log(b);");
                    stmt(x, "int total").insertAfter("check();").insertAfter("if (x) {\n    y();\n}");
                });
        edit("insert after the last statement", src, src.replace("return total;\n", "return total;\n        end();\n"),
                x -> stmt(x, "return").insertAfter("end();"));
        edit("insert in the middle of a line", "class A {\n    void f() { a(); }\n}\n",
                "class A {\n    void f() { z(); a(); b(); }\n}\n",
                x -> stmt(x, "a").insertBefore("z();").insertAfter("b();"));
        edit("insert around a replaced statement", src,
                src.replace("        return total;", "        pre();\n        return 0;\n        post();"),
                x -> stmt(x, "return").replace("return 0;").insertBefore("pre();").insertAfter("post();"));

        edit("the outer edit wins", src,
                src.replace("if (total > 0) {\n            log(total);\n        }", "skip();"),
                x -> {
                    stmt(x, "log(total)").remove();
                    stmt(x, "log(total)").insertBefore("never();");
                    stmt(x, "if").replace("skip();");
                });
        edit("with a call edit", src, src.replace("log(1);", "trace(1);").replace("return total;", "return 0;"),
                x -> {
                    x.calls("log").get(1).rename("trace");
                    stmt(x, "return").replace("return 0;");
                });
        edit("a call edit inside a replaced statement is dropped", src, src.replace("        log(1);", "        nothing();"),
                x -> {
                    x.calls("log").get(1).rename("trace");
                    stmt(x, "log(1)").replace("nothing();");
                });
        edit("method node", src, src.replace("\n\n    void other() {\n        log(1);\n    }", ""),
                x -> x.methods("other").get(0).remove());
        throwsEx("result that is not Java", RewriteException.class, () -> {
            JavaSource x = JavaSource.parse(src);
            stmt(x, "return").replace("return ;; }");
            x.text();
        });
    }

    // ---------------------------------------------------------------- if / while / for の絞り込み

    private static void queries() {
        String src = "class A {\n"
                + "    void f(int n) {\n"
                + "        // first\n"
                + "        if (DEBUG) {\n"
                + "            log(\"a\");\n"
                + "        }\n"
                + "        if ( DEBUG /* c */ )\n"
                + "            log(\"b\");\n"
                + "        if (n > 0) {\n"
                + "            run();\n"
                + "        } else if (DEBUG) {\n"
                + "            log(\"c\");\n"
                + "        } else {\n"
                + "            stop();\n"
                + "        }\n"
                + "        while (retry < 3) {\n"
                + "            retry++;\n"
                + "        }\n"
                + "        do {\n"
                + "            n--;\n"
                + "        } while (retry < 3);\n"
                + "        for (int i = 0; i < 10; i++) {\n"
                + "            if (DEBUG) log(\"d\");\n"
                + "        }\n"
                + "        for (String s : list) if (DEBUG) log(s);\n"
                + "    }\n"
                + "\n"
                + "    void g() {\n"
                + "        if (DEBUG) {\n"
                + "            log(\"g\");\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
        String noDebug = "class A {\n"
                + "    void f(int n) {\n"
                + "        // first\n"
                + "        if (n > 0) {\n"
                + "            run();\n"
                + "        }\n"
                + "        while (retry < 3) {\n"
                + "            retry++;\n"
                + "        }\n"
                + "        do {\n"
                + "            n--;\n"
                + "        } while (retry < 3);\n"
                + "        for (int i = 0; i < 10; i++) {\n"
                + "        }\n"
                + "        for (String s : list) {}\n"
                + "    }\n"
                + "\n"
                + "    void g() {\n"
                + "    }\n"
                + "}\n";
        JavaSource s = JavaSource.parse(src);
        eq("ifs", "7", String.valueOf(s.ifs().count()));
        eq("ifs with a condition, spaces and comments ignored", "6", String.valueOf(s.ifs().condition("DEBUG").count()));
        eq("condition written with other spacing", "1", String.valueOf(s.ifs().condition("n>0").count()));
        eq("condition that matches nothing", "0", String.valueOf(s.ifs().condition("DEBUG2").count()));
        eq("conditionMatches", "1", String.valueOf(s.ifs().conditionMatches("n>\\d+").count()));
        eq("conditionMatches must match the whole condition", "0", String.valueOf(s.ifs().conditionMatches("n").count()));
        eq("whiles does not include do-while", "1", String.valueOf(s.whiles().count()));
        eq("whiles with a condition", "1", String.valueOf(s.whiles().condition("retry < 3").count()));
        eq("fors", "2", String.valueOf(s.fors().count()));
        eq("for: the whole header", "1", String.valueOf(s.fors().condition("int i = 0; i < 10; i++").count()));
        eq("for-each header by regex", "1", String.valueOf(s.fors().conditionMatches("Strings:.*").count()));
        eq("body of a block", "1", String.valueOf(s.ifs().condition("DEBUG").body("log(\"a\");").count()));
        eq("body written with braces", "1", String.valueOf(s.ifs().body("{ log(\"a\"); }").count()));
        eq("body without braces", "1", String.valueOf(s.ifs().body("log(\"b\");").count()));
        eq("body does not look at else", "0", String.valueOf(s.ifs().body("stop();").count()));
        eq("bodyMatches", "6", String.valueOf(s.ifs().bodyMatches("log\\(.*\\);").count()));
        eq("for body", "1", String.valueOf(s.fors().body("if (DEBUG) log(\"d\");").count()));
        eq("where", "1", String.valueOf(s.ifs().where(n -> n.text().contains("\"g\"")).count()));
        eq("in one method", "1", String.valueOf(s.methods("g").get(0).ifs().condition("DEBUG").count()));
        eq("in one node", "1", String.valueOf(s.fors().list().get(0).ifs().count()));
        eq("list in order", "4", String.valueOf(s.ifs().condition("DEBUG").list().get(0).line()));
        StatementQuery all = s.ifs();
        all.condition("DEBUG");
        eq("a query is not changed by narrowing it", "7", String.valueOf(all.count()));
        eq("queries alone do not edit", "true", String.valueOf(s.text() == src));

        edit("remove every if (DEBUG)", src, noDebug,
                x -> eq("remove returns the count", "6", String.valueOf(x.ifs().condition("DEBUG").remove())));
        edit("remove an if with its else chain", src,
                src.substring(0, src.indexOf("        if (n > 0)")) + src.substring(src.indexOf("        while")),
                x -> x.ifs().condition("n > 0").remove());
        edit("remove a while", src, src.replace("        while (retry < 3) {\n            retry++;\n        }\n", ""),
                x -> x.whiles().condition("retry<3").remove());
        edit("remove both fors", src,
                src.substring(0, src.indexOf("        for (int")) + src.substring(src.indexOf("    }\n\n    void g")),
                x -> x.fors().remove());
        edit("remove in one method only", src, src.replace("        if (DEBUG) {\n            log(\"g\");\n        }\n", ""),
                x -> x.methods("g").get(0).ifs().remove());
        edit("else if at the end", "class A {\n    void f() {\n        if (a) {\n            x();\n        } else if (b) {\n            y();\n        }\n    }\n}\n",
                "class A {\n    void f() {\n        if (a) {\n            x();\n        }\n    }\n}\n",
                x -> x.ifs().condition("b").remove());
        edit("else if on its own line", "class A {\n    void f() {\n        if (a) {\n            x();\n        }\n        else if (b) {\n            y();\n        }\n        z();\n    }\n}\n",
                "class A {\n    void f() {\n        if (a) {\n            x();\n        }\n        z();\n    }\n}\n",
                x -> x.ifs().condition("b").remove());
        edit("else if without braces", "class A {\n    void f() {\n        if (a) x(); else if (b) y(); else z();\n    }\n}\n",
                "class A {\n    void f() {\n        if (a) x();\n    }\n}\n",
                x -> x.ifs().condition("b").remove());
        edit("body of a while without braces", "class A {\n    void f() {\n        while (a)\n            if (b) y();\n    }\n}\n",
                "class A {\n    void f() {\n        while (a)\n            {}\n    }\n}\n",
                x -> x.ifs().remove());
        edit("nested matches", "class A {\n    void f() {\n        if (D) {\n            if (D) {\n                x();\n            }\n        }\n        y();\n    }\n}\n",
                "class A {\n    void f() {\n        y();\n    }\n}\n",
                x -> eq("nested count", "2", String.valueOf(x.ifs().condition("D").remove())));
        edit("with a call edit", src, noDebug.replace("run()", "start()"),
                x -> {
                    x.calls("run").get(0).rename("start");
                    x.ifs().condition("DEBUG").remove();
                });
        edit("one-line if among others", "class A {\n    void f() { a(); if (D) b(); c(); }\n}\n",
                "class A {\n    void f() { a(); c(); }\n}\n", x -> x.ifs().remove());
    }

    // ---------------------------------------------------------------- 宣言の範囲

    private static void declarations() {
        String src = "class A {\n    // far\n\n    // mark\n    /** doc */\n    @Deprecated\n    int calc(int a) {\n        return a;\n    }\n\n"
                + "    int x; // tail\n\n    class In {\n        void g() {\n            new Object() {\n                void h() {}\n            };\n        }\n    }\n}\n";
        JavaSource s = JavaSource.parse(src);
        Declaration d = s.methods("calc").get(0).declaration();
        eq("declaration text is relative", "// mark\n/** doc */\n@Deprecated\nint calc(int a) {\n    return a;\n}", d.text());
        eq("declaration lines", "4-9 [    ] [    ]", d.firstLine() + "-" + d.lastLine() + " [" + d.indent() + "] [" + d.indentUnit() + "]");
        eq("field declaration", "int x; 11", s.fields("x").get(0).declaration().text() + " " + s.fields("x").get(0).declaration().firstLine());
        eq("signature", "calc(int)", s.methods("calc").get(0).signature());
        eq("classPath", "A A.In null A", s.methods("calc").get(0).classPath() + " " + s.methods("g").get(0).classPath() + " "
                + s.methods("h").get(0).classPath() + " " + s.fields("x").get(0).classPath());
        s.detachComments(c -> c.contains("mark"));
        eq("detached comment is not part of the declaration", "5", String.valueOf(s.methods("calc").get(0).declaration().firstLine()));

        edit("replaceDeclaration", src, src.replace("    // mark\n    /** doc */\n    @Deprecated\n    int calc(int a) {\n        return a;\n    }",
                        "    long calc(int a) {\n\n        return 1;\n    }"),
                x -> x.methods("calc").get(0).replaceDeclaration("long calc(int a) {\n\n    return 1;\n}"));
        edit("removeDeclaration keeps the far comment", src, src.replace("    // mark\n    /** doc */\n    @Deprecated\n    int calc(int a) {\n        return a;\n    }\n\n", ""),
                x -> x.methods("calc").get(0).removeDeclaration());
        edit("removeDeclaration keeps the comment at the end of the line", src, src.replace("    int x; // tail", "     // tail"),
                x -> x.fields("x").get(0).removeDeclaration());
        edit("removeDeclaration of the last member", "class A {\n    int a;\n\n    void f() {}\n}\n", "class A {\n    int a;\n}\n",
                x -> x.methods("f").get(0).removeDeclaration());
        edit("shiftInsertions moves a copied field down", "class A {\n    int a;\n    // end\n\n    void m() {}\n}\n",
                "class A {\n    int a;\n    // end\n    int b;\n\n    void m() {}\n}\n",
                x -> {
                    x.shiftInsertions(line -> line == 2 ? 3 : line);
                    x.copy(JavaSource.parse("class A {\n    int b;\n}\n").fields("b").get(0));
                });
    }

    private static void accessors() {
        JavaSource src = JavaSource.parse("import java.util.*;\n"
                + "class A<T> {\n"
                + "    A(int x) { this(x, 1); }\n"
                + "    A(int x, int y) {}\n"
                + "    int calc(int a) { return a; }\n"
                + "    void run() {\n"
                + "        map.put(\"KEY\", \"VALUE\");\n"
                + "        map.put(key(1, 2), other.get( \"x\" ));\n"
                + "        empty();\n"
                + "        new Foo(1, \"two\", three());\n"
                + "        new Bar();\n"
                + "    }\n"
                + "    Map<String, List<Integer>> names() { return null; }\n"
                + "    static <U> U[] pick(U... xs) { return xs; }\n"
                + "    int[] old()[] { return null; }\n"
                + "    @Deprecated public final java.util.List<? extends T> wild() { return null; }\n"
                + "    interface I {\n"
                + "        String name();\n"
                + "        default void hello() {}\n"
                + "        <V> V generic(V v);\n"
                + "    }\n"
                + "}\n");
        eq("return types", "calc=int, run=void, names=Map<String, List<Integer>>, pick=U[], old=int[][], "
                        + "wild=java.util.List<? extends T>, name=String, hello=void, generic=V",
                src.methods().stream().map(m -> m.name() + "=" + m.returnType()).collect(java.util.stream.Collectors.joining(", ")));
        eq("constructors have no return type", "null null",
                src.constructors().get(0).returnType() + " " + src.constructors().get(1).returnType());

        List<CallEdit> puts = src.calls("put");
        eq("arguments of a call", "[\"KEY\", \"VALUE\"]", puts.get(0).arguments().stream().map(Node::text).collect(java.util.stream.Collectors.toList()).toString());
        eq("arguments that are calls", "[key(1, 2), other.get( \"x\" )]",
                puts.get(1).arguments().stream().map(Node::text).collect(java.util.stream.Collectors.toList()).toString());
        eq("no arguments", "0 0", src.calls("empty").get(0).arguments().size() + " " + src.creations("Bar").get(0).arguments().size());
        eq("arguments of new", "[1, \"two\", three()]",
                src.creations("Foo").get(0).arguments().stream().map(Node::text).collect(java.util.stream.Collectors.toList()).toString());
        eq("arguments of this(...)", "[x, 1]", src.calls("this").get(0).arguments().stream().map(Node::text).collect(java.util.stream.Collectors.toList()).toString());
        eq("arguments match the count", "true", String.valueOf(src.calls().stream().allMatch(c -> c.arguments().size() == c.argumentCount())));
        puts.get(0).arguments().get(1).replace("\"NEW\"");
        eq("an argument can be replaced", "true", String.valueOf(src.text().contains("map.put(\"KEY\", \"NEW\");")));
    }

    private static void enclosingMethods() {
        JavaSource src = JavaSource.parse("class A {\n"
                + "    int field = inField(1);\n"
                + "    static { inInit(2); }\n"
                + "    A() { inCtor(3); }\n"
                + "    void run(int code) {\n"
                + "        if (code > 0) { inRun(4); }\n"
                + "        Runnable r = new Runnable() {\n"
                + "            public void run() { inAnon(5); }\n"
                + "        };\n"
                + "        list.forEach(x -> inLambda(6));\n"
                + "    }\n"
                + "    interface I { default void hello() { inDefault(7); } }\n"
                + "    <T> T generic(T t) { return inGeneric(t); }\n"
                + "}\n");
        eq("enclosing method of each call",
                "inField=null, inInit=null, inCtor=A#<init>(), inRun=A#run(int), inAnon=A#run(), forEach=A#run(int), "
                        + "inLambda=A#run(int), inDefault=I#hello(), inGeneric=A#generic(T)",
                src.calls().stream().map(c -> {
                    MethodEdit m = c.node().enclosingMethod();
                    return c.name() + "=" + (m == null ? "null" : m.enclosingClassName() + "#" + m.signature());
                }).collect(java.util.stream.Collectors.joining(", ")));
        MethodEdit anon = src.calls("inAnon").get(0).node().enclosingMethod();
        eq("the same MethodEdit as methods()", "true", String.valueOf(src.methods("run").contains(anon)
                && src.calls("inCtor").get(0).node().enclosingMethod() == src.constructors().get(0)));
        eq("from a method inside an anonymous class to the outer method", "run(int)", anon.node().enclosingMethod().signature());
        eq("a method directly in a class has no enclosing method", "null",
                String.valueOf(src.methods("generic").get(0).node().enclosingMethod()));
        eq("statements know their method", "run(int)", src.ifs().list().get(0).enclosingMethod().signature());
        src.calls("inRun").get(0).node().enclosingMethod().rename("start");
        eq("the method found can be edited", "true", String.valueOf(src.text().contains("void start(int code)")));
    }

    private static void enclosingClasses() {
        JavaSource src = JavaSource.parse("package p;\n"
                + "import java.util.*;\n"
                + "class A {\n"
                + "    int field = inA(1);\n"
                + "    void run() {\n"
                + "        Runnable r = new Runnable() {\n"
                + "            public void run() { inAnon(2); }\n"
                + "        };\n"
                + "        class Local { void go() { inLocal(3); } }\n"
                + "    }\n"
                + "    static class In {\n"
                + "        void f() { inIn(4); }\n"
                + "        interface I { default void hello() { inI(5); } }\n"
                + "    }\n"
                + "    enum E { X; void g() { inE(6); } }\n"
                + "    record R(int v) { int twice() { return inR(v); } }\n"
                + "}\n");
        eq("enclosing class of each call", "inA=A, inAnon=A, inLocal=Local, inIn=In, inI=I, inE=E, inR=R",
                src.calls().stream().map(c -> c.name() + "=" + c.node().enclosingClassName())
                        .collect(java.util.stream.Collectors.joining(", ")));
        eq("the same names as CallEdit.enclosingClassName()", "true",
                String.valueOf(src.calls().stream().allMatch(c -> c.enclosingClassName().equals(c.node().enclosingClassName()))));
        Node in = src.calls("inIn").get(0).node().enclosingClass();
        eq("the class node", "true", String.valueOf(in.is(JavaParser.ClassDeclarationContext.class)
                && in.text().startsWith("class In {") && in.line() == 11));
        eq("kinds", "Interface Enum Record",
                kind(src.calls("inI").get(0).node().enclosingClass()) + " " + kind(src.calls("inE").get(0).node().enclosingClass())
                        + " " + kind(src.calls("inR").get(0).node().enclosingClass()));
        eq("outward, one class at a time", "I In A null",
                src.calls("inI").get(0).node().enclosingClassName() + " " + src.calls("inI").get(0).node().enclosingClass().enclosingClassName()
                        + " " + in.enclosingClassName() + " " + in.enclosingClass().enclosingClass());
        eq("outside any class", "null []", src.findAll(JavaParser.ImportDeclarationContext.class).get(0).enclosingClass()
                + " [" + src.findAll(JavaParser.PackageDeclarationContext.class).get(0).enclosingClassName() + "]");
        eq("members of the class found", "f hello", in.findAll(JavaParser.MethodDeclarationContext.class).size() == 1
                ? src.methods().stream().filter(m -> m.node().enclosingClass() == in || m.node().enclosingClass().enclosingClass() == in)
                        .map(MethodEdit::name).collect(java.util.stream.Collectors.joining(" ")) : "?");
    }

    private static String kind(Node n) {
        return n.context().getClass().getSimpleName().replace("DeclarationContext", "");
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
