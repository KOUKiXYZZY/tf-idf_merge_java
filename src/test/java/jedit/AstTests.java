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
        creations();
        operators();
        lambdas();
        types();
        annotationsAndParameters();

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

    // ---------------------------------------------------------------- new、配列の初期値、クラスリテラル

    private static void creations() {
        {
            ObjectCreation n = first(ObjectCreation.class, E("new a.b.C<T>(1) { int f; }"), "new a.b.C<T>(1) { int f; }");
            read("n.typeName()", "C", () -> n.typeName());
            read("n.type()", "a.b.C<T>", () -> n.type());
            read("n.type().name()", "a.b.C", () -> n.type().name());
            read("n.type().typeArguments()", "T", () -> n.type().typeArguments());
            read("n.arguments()", "1", () -> n.arguments());
            read("n.outer()", "null", () -> n.outer());
            read("n.hasBody()", "true", () -> n.hasBody());
        }
        {
            ObjectCreation n = first(ObjectCreation.class, E("new C()"), "new C()");
            read("n.hasBody()", "false", () -> n.hasBody());
            read("n.arguments()", "", () -> n.arguments());
        }
        {
            ObjectCreation n = first(ObjectCreation.class, E("outer.new D(1)"), "outer.new D(1)");
            read("n.text()", "outer.new D(1)", () -> n.text());
            read("n.typeName()", "D", () -> n.typeName());
            read("n.type()", "null", () -> n.type());
            read("n.outer()", "outer", () -> n.outer());
            read("n.arguments()", "1", () -> n.arguments());
        }
        {
            MethodCall n = first(MethodCall.class, E("new C().go()"), "new C().go()");
            read("kind(n.receiver())", "ObjectCreation", () -> kind(n.receiver()));
        }
        {
            JavaSource s = group(ArrayCreation.class, E("new int[3][]"), "new int[3][]");
            ArrayCreation n = first(s, ArrayCreation.class);
            read("n.elementType().name()", "int", () -> n.elementType().name());
            read("n.dimensions()", "3", () -> n.dimensions());
            read("n.dimensionCount()", "2", () -> n.dimensionCount());
            read("n.initializer()", "null", () -> n.initializer());
            read("s.find(ObjectCreation.class)", "", () -> s.find(ObjectCreation.class));
        }
        {
            ArrayCreation n = first(ArrayCreation.class, E("new int[] {1, 2}"), "new int[] {1, 2}");
            read("n.dimensions()", "", () -> n.dimensions());
            read("n.dimensionCount()", "1", () -> n.dimensionCount());
            read("n.initializer()", "{1, 2}", () -> n.initializer());
            read("n.initializer().elements()", "1 ~ 2", () -> n.initializer().elements());
        }
        {
            JavaSource s = group(ArrayInitializer.class, S("int[][] v = {{1}, {2, 3}};"), "int[][] v = {{1}, {2, 3}};");
            read("s.find(ArrayInitializer.class)", "{{1}, {2, 3}} ~ {1} ~ {2, 3}", () -> s.find(ArrayInitializer.class));
        }
        {
            ClassLiteral n = first(ClassLiteral.class, E("int.class"), "int.class");
            read("n.type().name()", "int", () -> n.type().name());
            read("n.type().isPrimitive()", "true", () -> n.type().isPrimitive());
        }
        {
            ClassLiteral n = first(ClassLiteral.class, E("void.class"), "void.class");
            read("n.type().isVoid()", "true", () -> n.type().isVoid());
        }
        {
            ClassLiteral n = first(ClassLiteral.class, E("String[].class"), "String[].class");
            read("n.type()", "String[]", () -> n.type());
            read("n.type().name()", "String", () -> n.type().name());
            read("n.type().arrayDimensions()", "1", () -> n.type().arrayDimensions());
        }
    }

    // ---------------------------------------------------------------- 演算子、instanceof、条件、キャスト

    private static void operators() {
        {
            Unary n = first(Unary.class, E("-a"), "-a");
            read("n.operator()", "-", () -> n.operator());
            read("n.operand()", "a", () -> n.operand());
            read("n.isPostfix()", "false", () -> n.isPostfix());
        }
        {
            Unary n = first(Unary.class, S("i++;"), "i++;");
            read("n.operator()", "++", () -> n.operator());
            read("n.operand()", "i", () -> n.operand());
            read("n.isPostfix()", "true", () -> n.isPostfix());
        }
        {
            Unary n = first(Unary.class, S("--i;"), "--i;");
            read("n.operator()", "--", () -> n.operator());
            read("n.isPostfix()", "false", () -> n.isPostfix());
        }
        {
            Binary n = first(Binary.class, E("a + b * c"), "a + b * c");
            read("n.left()", "a", () -> n.left());
            read("n.operator()", "+", () -> n.operator());
            read("n.right()", "b * c", () -> n.right());
        }
        binaryOperator("a << b", "<<");
        binaryOperator("a >>> b", ">>>");
        binaryOperator("a >= b", ">=");
        {
            JavaSource s = group(Assignment.class, S("y += 2;"), "y += 2;");
            Assignment n = first(s, Assignment.class);
            read("n.target()", "y", () -> n.target());
            read("n.operator()", "+=", () -> n.operator());
            read("n.value()", "2", () -> n.value());
            read("s.find(Binary.class)", "", () -> s.find(Binary.class));
        }
        {
            Assignment n = first(Assignment.class, S("a = b = c;"), "a = b = c;");
            read("n.target()", "a", () -> n.target());
            read("n.value()", "b = c", () -> n.value());
            read("kind(n.value())", "Assignment", () -> kind(n.value()));
        }
        {
            Assignment n = first(Assignment.class, S("y >>>= 1;"), "y >>>= 1;");
            read("n.operator()", ">>>=", () -> n.operator());
        }
        {
            InstanceOf n = first(InstanceOf.class, E("a instanceof String"), "a instanceof String");
            read("n.expression()", "a", () -> n.expression());
            read("n.type().name()", "String", () -> n.type().name());
            read("n.pattern()", "null", () -> n.pattern());
        }
        {
            InstanceOf n = first(InstanceOf.class, E("a instanceof String s"), "a instanceof String s");
            read("n.type()", "null", () -> n.type());
            read("n.pattern()", "String s", () -> n.pattern());
            read("n.pattern().typeName()", "String", () -> n.pattern().typeName());
            read("n.pattern().variableName()", "s", () -> n.pattern().variableName());
            read("n.pattern().type()", "null", () -> n.pattern().type());
            read("n.find(Type.class)", "", () -> n.find(Type.class));
        }
        {
            InstanceOf n = first(InstanceOf.class, E("a instanceof List<String> s"), "a instanceof List<String> s");
            read("n.pattern().typeName()", "List", () -> n.pattern().typeName());
            read("n.pattern().variableName()", "s", () -> n.pattern().variableName());
            read("n.pattern().type()", "null", () -> n.pattern().type());
        }
        {
            InstanceOf n = first(InstanceOf.class, E("a instanceof final String s"), "a instanceof final String s");
            read("n.type()", "null", () -> n.type());
            read("n.pattern()", "final String s", () -> n.pattern());
            read("n.pattern().type().name()", "String", () -> n.pattern().type().name());
            read("n.pattern().typeName()", "String", () -> n.pattern().typeName());
            read("n.pattern().variableName()", "s", () -> n.pattern().variableName());
            read("n.pattern().components()", "", () -> n.pattern().components());
        }
        {
            InstanceOf n = first(InstanceOf.class, E("a instanceof Point(int p, int q)"), "a instanceof Point(int p, int q)");
            read("n.pattern().typeName()", "Point", () -> n.pattern().typeName());
            read("n.pattern().type().name()", "Point", () -> n.pattern().type().name());
            read("n.pattern().variableName()", "null", () -> n.pattern().variableName());
            read("n.pattern().components()", "int p ~ int q", () -> n.pattern().components());
            read("n.pattern().components().get(0).variableName()", "p",
                    () -> n.pattern().components().get(0).variableName());
            read("n.pattern().components().get(0).type().name()", "int",
                    () -> n.pattern().components().get(0).type().name());
        }
        {
            Conditional n = first(Conditional.class, E("a ? b : c"), "a ? b : c");
            read("n.condition()", "a", () -> n.condition());
            read("n.thenExpression()", "b", () -> n.thenExpression());
            read("n.elseExpression()", "c", () -> n.elseExpression());
        }
        {
            Cast n = first(Cast.class, E("(T) y"), "(T) y");
            read("n.type().name()", "T", () -> n.type().name());
            read("n.types()", "T", () -> n.types());
            read("n.expression()", "y", () -> n.expression());
        }
        {
            Cast n = first(Cast.class, E("(A & B) y"), "(A & B) y");
            read("n.type().name()", "A", () -> n.type().name());
            read("n.types()", "A ~ B", () -> n.types());
        }
    }

    private static void binaryOperator(String expression, String expected) {
        Binary n = first(Binary.class, E(expression), expression);
        read("n.operator()", expected, () -> n.operator());
    }

    // ---------------------------------------------------------------- ラムダ式、メソッド参照、呼び出しの型引数

    private static void lambdas() {
        {
            Lambda n = first(Lambda.class, E("y -> y + 1"), "y -> y + 1");
            read("n.parameters()", "y", () -> n.parameters());
            read("n.parameters().get(0).name()", "y", () -> n.parameters().get(0).name());
            read("n.parameters().get(0).type()", "null", () -> n.parameters().get(0).type());
            read("n.body()", "y + 1", () -> n.body());
            read("kind(n.body())", "Binary", () -> kind(n.body()));
        }
        {
            Lambda n = first(Lambda.class, E("(a, b) -> a"), "(a, b) -> a");
            read("n.parameters()", "a ~ b", () -> n.parameters());
        }
        {
            Lambda n = first(Lambda.class, E("(int a, final int b) -> a"), "(int a, final int b) -> a");
            read("n.parameters().get(1).name()", "b", () -> n.parameters().get(1).name());
            read("n.parameters().get(1).type().name()", "int", () -> n.parameters().get(1).type().name());
            read("n.parameters().get(1).isFinal()", "true", () -> n.parameters().get(1).isFinal());
            read("n.parameters().get(0).isFinal()", "false", () -> n.parameters().get(0).isFinal());
        }
        {
            Lambda n = first(Lambda.class, E("(var a, var b) -> a"), "(var a, var b) -> a");
            read("n.parameters().get(0).name()", "a", () -> n.parameters().get(0).name());
            read("n.parameters().get(0).type()", "null", () -> n.parameters().get(0).type());
        }
        {
            Lambda n = first(Lambda.class, E("() -> 1"), "() -> 1");
            read("n.parameters()", "", () -> n.parameters());
            read("kind(n.body())", "Literal", () -> kind(n.body()));
        }
        {
            MethodReference n = first(MethodReference.class, E("String::valueOf"), "String::valueOf");
            read("kind(n.scope())", "Name", () -> kind(n.scope()));
            read("n.scope()", "String", () -> n.scope());
            read("n.name()", "valueOf", () -> n.name());
            read("n.typeArguments()", "", () -> n.typeArguments());
        }
        {
            MethodReference n = first(MethodReference.class, E("int[]::new"), "int[]::new");
            read("kind(n.scope())", "Type", () -> kind(n.scope()));
            read("n.name()", "new", () -> n.name());
        }
        {
            MethodReference n = first(MethodReference.class, E("ArrayList::new"), "ArrayList::new");
            read("kind(n.scope())", "Type", () -> kind(n.scope()));
        }
        {
            MethodReference n = first(MethodReference.class, E("this::<T>foo"), "this::<T>foo");
            read("kind(n.scope())", "This", () -> kind(n.scope()));
            read("n.name()", "foo", () -> n.name());
            read("n.typeArguments()", "T", () -> n.typeArguments());
        }
        {
            MethodCall n = first(MethodCall.class, E("obj.<T, U>foo(1)"), "obj.<T, U>foo(1)");
            read("n.typeArguments()", "T ~ U", () -> n.typeArguments());
        }
        {
            MethodCall n = first(MethodCall.class, E("foo(1)"), "foo(1)");
            read("n.typeArguments()", "", () -> n.typeArguments());
        }
        {
            MethodCall n = first(MethodCall.class, S("<T>foo(1);"), "<T>foo(1);");
            read("n.typeArguments()", "T", () -> n.typeArguments());
        }
    }

    // ---------------------------------------------------------------- 型、型引数の宣言

    private static void types() {
        {
            Type n = first(Type.class, C("List<? extends T> a;"), "List<? extends T> a;");
            read("n.name()", "List", () -> n.name());
            read("n.typeArguments()", "? extends T", () -> n.typeArguments());
            read("n.typeArguments().get(0).isWildcard()", "true", () -> n.typeArguments().get(0).isWildcard());
            read("n.typeArguments().get(0).hasSuperBound()", "false", () -> n.typeArguments().get(0).hasSuperBound());
            read("n.typeArguments().get(0).bounds()", "T", () -> n.typeArguments().get(0).bounds());
            read("n.typeArguments().get(0).name()", "?", () -> n.typeArguments().get(0).name());
            read("n.arrayDimensions()", "0", () -> n.arrayDimensions());
            read("n.isPrimitive()", "false", () -> n.isPrimitive());
            read("n.isWildcard()", "false", () -> n.isWildcard());
        }
        {
            Type n = first(Type.class, C("Map.Entry<K, ? super V>[] b;"), "Map.Entry<K, ? super V>[] b;");
            read("n.text()", "Map.Entry<K, ? super V>[]", () -> n.text());
            read("n.name()", "Map.Entry", () -> n.name());
            read("n.arrayDimensions()", "1", () -> n.arrayDimensions());
            read("n.typeArguments()", "K ~ ? super V", () -> n.typeArguments());
            read("n.typeArguments().get(1).hasSuperBound()", "true", () -> n.typeArguments().get(1).hasSuperBound());
            read("n.typeArguments().get(0).isWildcard()", "false", () -> n.typeArguments().get(0).isWildcard());
            read("n.typeArguments().get(0).name()", "K", () -> n.typeArguments().get(0).name());
        }
        {
            Type n = first(Type.class, C("java.util.List<String> c;"), "java.util.List<String> c;");
            read("n.name()", "java.util.List", () -> n.name());
        }
        {
            Type n = first(Type.class, C("Outer<A>.Inner<B> d;"), "Outer<A>.Inner<B> d;");
            read("n.name()", "Outer.Inner", () -> n.name());
            read("n.typeArguments()", "A ~ B", () -> n.typeArguments());
        }
        {
            Type n = first(Type.class, C("int @M [] e;"), "int @M [] e;");
            read("n.name()", "int", () -> n.name());
            read("n.isPrimitive()", "false", () -> n.isPrimitive());
            read("n.arrayDimensions()", "1", () -> n.arrayDimensions());
            read("n.annotations()", "@M", () -> n.annotations());
        }
        {
            Type n = first(Type.class, C("int f;"), "int f;");
            read("n.isPrimitive()", "true", () -> n.isPrimitive());
            read("n.isVoid()", "false", () -> n.isVoid());
        }
        {
            Type n = first(Type.class, C("List<?> g;"), "List<?> g;");
            read("n.typeArguments().get(0).isWildcard()", "true", () -> n.typeArguments().get(0).isWildcard());
            read("n.typeArguments().get(0).bounds()", "", () -> n.typeArguments().get(0).bounds());
        }
        {
            Type n = first(Type.class, C("void f() { }"), "void f() { }");
            read("n.isVoid()", "true", () -> n.isVoid());
            read("n.name()", "void", () -> n.name());
        }
        {
            JavaSource s = group(Type.class, C("int f() { return 0; }"), "int f() { return 0; }");
            read("s.find(Type.class)", "int", () -> s.find(Type.class));
        }
        {
            JavaSource s = group(Type.class, C("List<String> h;"), "List<String> h;");
            read("s.find(Type.class)", "List<String> ~ String", () -> s.find(Type.class));
        }
        {
            JavaSource s = group(Type.class, C("void f() throws E, x.F { }"), "void f() throws E, x.F { }");
            read("s.find(Type.class)", "void ~ E ~ x.F", () -> s.find(Type.class));
            read("s.find(Type.class).get(2).name()", "x.F", () -> s.find(Type.class).get(2).name());
        }
        {
            String src = "class A<T extends B & C, U> { }";
            JavaSource s = group(TypeParameter.class, src, src);
            TypeParameter n = first(s, TypeParameter.class);
            read("s.find(TypeParameter.class)", "T extends B & C ~ U", () -> s.find(TypeParameter.class));
            read("n.name()", "T", () -> n.name());
            read("n.bounds()", "B ~ C", () -> n.bounds());
            read("s.find(TypeParameter.class).get(1).bounds()", "", () -> s.find(TypeParameter.class).get(1).bounds());
        }
    }

    // ---------------------------------------------------------------- アノテーション、仮引数

    private static void annotationsAndParameters() {
        {
            String member = "@X(1) @Y(a = 1, b = {2, 3}) @Z @p.Q(value = 5) void h() { }";
            JavaSource s = group(Annotation.class, C(member), member);
            Annotation n = first(s, Annotation.class);
            List<Annotation> a = s.find(Annotation.class);
            read("s.find(Annotation.class)", "@X(1) ~ @Y(a = 1, b = {2, 3}) ~ @Z ~ @p.Q(value = 5)", () -> a);
            read("n.name()", "X", () -> n.name());
            read("n.names()", "", () -> n.names());
            read("n.value()", "1", () -> n.value());
            read("n.value(\"value\")", "1", () -> n.value("value"));
            read("a.get(1).name()", "Y", () -> a.get(1).name());
            read("a.get(1).names()", "a b", () -> a.get(1).names());
            read("a.get(1).value()", "null", () -> a.get(1).value());
            read("a.get(1).value(\"a\")", "1", () -> a.get(1).value("a"));
            read("kind(a.get(1).value(\"b\"))", "ArrayInitializer", () -> kind(a.get(1).value("b")));
            read("((ArrayInitializer) a.get(1).value(\"b\")).elements()", "2 ~ 3",
                    () -> ((ArrayInitializer) a.get(1).value("b")).elements());
            read("a.get(1).value(\"c\")", "null", () -> a.get(1).value("c"));
            read("a.get(2).names()", "", () -> a.get(2).names());
            read("a.get(2).value()", "null", () -> a.get(2).value());
            read("a.get(3).name()", "p.Q", () -> a.get(3).name());
            read("a.get(3).names()", "value", () -> a.get(3).names());
            read("a.get(3).value()", "5", () -> a.get(3).value());
        }
        {
            JavaSource s = group(Annotation.class, C("@A({@B, @C(1)}) int f;"), "@A({@B, @C(1)}) int f;");
            Annotation n = first(s, Annotation.class);
            read("kind(n.value())", "ArrayInitializer", () -> kind(n.value()));
            read("kinds(((ArrayInitializer) n.value()).elements())", "Annotation Annotation",
                    () -> kinds(((ArrayInitializer) n.value()).elements()));
            read("s.find(Annotation.class).size()", "3", () -> s.find(Annotation.class).size());
        }
        {
            String member = "void f(final T a, @N String c, int... b) { }";
            JavaSource s = group(Parameter.class, C(member), member);
            List<Parameter> p = s.find(Parameter.class);
            read("s.find(Parameter.class)", "final T a ~ @N String c ~ int... b", () -> p);
            read("p.get(0).name()", "a", () -> p.get(0).name());
            read("p.get(0).isFinal()", "true", () -> p.get(0).isFinal());
            read("p.get(0).type().name()", "T", () -> p.get(0).type().name());
            read("p.get(0).isVarArgs()", "false", () -> p.get(0).isVarArgs());
            read("p.get(1).annotations()", "@N", () -> p.get(1).annotations());
            read("p.get(1).isFinal()", "false", () -> p.get(1).isFinal());
            read("p.get(2).name()", "b", () -> p.get(2).name());
            read("p.get(2).isVarArgs()", "true", () -> p.get(2).isVarArgs());
            read("p.get(2).type().name()", "int", () -> p.get(2).type().name());
        }
        {
            String src = "record P(@X int a, String... b) { }";
            JavaSource s = group(Parameter.class, src, src);
            Parameter n = first(s, Parameter.class);
            read("s.find(Parameter.class)", "@X int a ~ String... b", () -> s.find(Parameter.class));
            read("n.name()", "a", () -> n.name());
            read("n.annotations()", "@X", () -> n.annotations());
            read("n.type().name()", "int", () -> n.type().name());
            read("s.find(Parameter.class).get(1).isVarArgs()", "true", () -> s.find(Parameter.class).get(1).isVarArgs());
        }
        {
            JavaSource s = group(Parameter.class, C("void h(A this, int x) { }"), "void h(A this, int x) { }");
            read("s.find(Parameter.class)", "int x", () -> s.find(Parameter.class));
        }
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
        return first(group(kind, source, content), kind);
    }

    /** s の中の、そのクラスの最初のもの。なければ null（以後の read が失敗として数える）。 */
    private static <T extends AstNode> T first(JavaSource s, Class<T> kind) {
        List<T> found = s.find(kind);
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
