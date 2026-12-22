package jedit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import jedit.ast.Annotation;
import jedit.ast.AstNode;
import jedit.ast.CompilationUnit;
import jedit.ast.ImportDecl;
import jedit.ast.PackageDecl;
import jedit.ast.Parameter;
import jedit.ast.Type;
import jedit.ast.TypeParameter;
import jedit.ast.Variable;
import jedit.ast.decl.AnnotationDecl;
import jedit.ast.decl.AnnotationMember;
import jedit.ast.decl.ClassDecl;
import jedit.ast.decl.ConstructorDecl;
import jedit.ast.decl.Decl;
import jedit.ast.decl.EnumConstant;
import jedit.ast.decl.EnumDecl;
import jedit.ast.decl.FieldDecl;
import jedit.ast.decl.Initializer;
import jedit.ast.decl.InterfaceDecl;
import jedit.ast.decl.MethodDecl;
import jedit.ast.decl.RecordDecl;
import jedit.ast.decl.TypeDecl;
import jedit.ast.expr.ArrayAccess;
import jedit.ast.expr.ArrayCreation;
import jedit.ast.expr.ArrayInitializer;
import jedit.ast.expr.Assignment;
import jedit.ast.expr.Binary;
import jedit.ast.expr.Cast;
import jedit.ast.expr.ClassLiteral;
import jedit.ast.expr.Conditional;
import jedit.ast.expr.ConstructorCall;
import jedit.ast.expr.Expression;
import jedit.ast.expr.FieldAccess;
import jedit.ast.expr.InstanceOf;
import jedit.ast.expr.Lambda;
import jedit.ast.expr.Literal;
import jedit.ast.expr.MatchPattern;
import jedit.ast.expr.MethodCall;
import jedit.ast.expr.MethodReference;
import jedit.ast.expr.Name;
import jedit.ast.expr.ObjectCreation;
import jedit.ast.expr.Parenthesized;
import jedit.ast.expr.Super;
import jedit.ast.expr.SwitchExpression;
import jedit.ast.expr.This;
import jedit.ast.expr.Unary;
import jedit.ast.stmt.Assert;
import jedit.ast.stmt.Block;
import jedit.ast.stmt.Break;
import jedit.ast.stmt.CatchClause;
import jedit.ast.stmt.Continue;
import jedit.ast.stmt.DoWhile;
import jedit.ast.stmt.Empty;
import jedit.ast.stmt.ExpressionStatement;
import jedit.ast.stmt.For;
import jedit.ast.stmt.ForEach;
import jedit.ast.stmt.If;
import jedit.ast.stmt.Labeled;
import jedit.ast.stmt.LocalTypeStatement;
import jedit.ast.stmt.LocalVariable;
import jedit.ast.stmt.Resource;
import jedit.ast.stmt.Return;
import jedit.ast.stmt.Statement;
import jedit.ast.stmt.Switch;
import jedit.ast.stmt.SwitchCase;
import jedit.ast.stmt.Synchronized;
import jedit.ast.stmt.Throw;
import jedit.ast.stmt.Try;
import jedit.ast.stmt.While;
import jedit.ast.stmt.Yield;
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
        statements();
        loops();
        tries();
        switches();
        jumps();
        rewrites();
        declarations();
        declarationRewrites();
        unusualFiles();
        allSyntax();
        bridges();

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

    // ---------------------------------------------------------------- ブロック、ローカル変数、式の文、if

    private static void statements() {
        {
            JavaSource s = group(Block.class, S("{ a(); b(); }"), "{ a(); b(); }");
            Block n = first(s, Block.class);
            read("s.find(Block.class).size()", "2", () -> s.find(Block.class).size());
            read("kinds(n.statements())", "Block", () -> kinds(n.statements()));
            read("s.find(Block.class).get(1).statements()", "a(); ~ b();", () -> s.find(Block.class).get(1).statements());
            read("n.node().is(JavaParser.BlockContext.class)", "true", () -> n.node().is(JavaParser.BlockContext.class));
            read("s.find(Block.class).get(1).node().is(JavaParser.StatementContext.class)", "true",
                    () -> s.find(Block.class).get(1).node().is(JavaParser.StatementContext.class));
        }
        {
            LocalVariable n = first(LocalVariable.class, S("final int a = 1, b[];"), "final int a = 1, b[];");
            read("n.text()", "final int a = 1, b[];", () -> n.text());
            read("n.type().name()", "int", () -> n.type().name());
            read("n.isFinal()", "true", () -> n.isFinal());
            read("n.variables()", "a = 1 ~ b[]", () -> n.variables());
            read("n.variables().get(0).name()", "a", () -> n.variables().get(0).name());
            read("n.variables().get(0).initializer()", "1", () -> n.variables().get(0).initializer());
            read("n.variables().get(1).name()", "b", () -> n.variables().get(1).name());
            read("n.variables().get(1).arrayDimensions()", "1", () -> n.variables().get(1).arrayDimensions());
            read("n.variables().get(1).initializer()", "null", () -> n.variables().get(1).initializer());
            read("n.variables().get(0).type() == n.type()", "true", () -> n.variables().get(0).type() == n.type());
        }
        {
            LocalVariable n = first(LocalVariable.class, S("var v = 2;"), "var v = 2;");
            read("n.type()", "null", () -> n.type());
            read("n.variables().size()", "1", () -> n.variables().size());
            read("n.variables().get(0).name()", "v", () -> n.variables().get(0).name());
            read("n.variables().get(0).initializer()", "2", () -> n.variables().get(0).initializer());
            read("n.variables().get(0).type()", "null", () -> n.variables().get(0).type());
        }
        {
            LocalVariable n = first(LocalVariable.class, S("@X List<String> xs;"), "@X List<String> xs;");
            read("n.annotations()", "@X", () -> n.annotations());
            read("n.isFinal()", "false", () -> n.isFinal());
        }
        {
            LocalTypeStatement n = first(LocalTypeStatement.class, S("class L { }"), "class L { }");
            read("n.text()", "class L { }", () -> n.text());
        }
        {
            JavaSource s = group(ExpressionStatement.class, S("foo(bar());"), "foo(bar());");
            ExpressionStatement n = first(s, ExpressionStatement.class);
            read("n.text()", "foo(bar());", () -> n.text());
            read("kind(n.expression())", "MethodCall", () -> kind(n.expression()));
            read("s.find(MethodCall.class).get(0).statement()", "foo(bar());",
                    () -> s.find(MethodCall.class).get(0).statement());
            read("s.find(MethodCall.class).get(1).statement()", "null", () -> s.find(MethodCall.class).get(1).statement());
        }
        {
            MethodCall n = first(MethodCall.class, S("int v = calc();"), "int v = calc();");
            read("n.statement()", "null", () -> n.statement());
        }
        {
            String statement = "if (a) b(); else if (c) d(); else { e(); }";
            JavaSource s = group(If.class, S(statement), statement);
            If n = first(s, If.class);
            read("n.condition()", "a", () -> n.condition());
            read("n.thenBranch()", "b();", () -> n.thenBranch());
            read("kind(n.thenBranch())", "ExpressionStatement", () -> kind(n.thenBranch()));
            read("kind(n.elseBranch())", "If", () -> kind(n.elseBranch()));
            read("((If) n.elseBranch()).condition()", "c", () -> ((If) n.elseBranch()).condition());
            read("kind(((If) n.elseBranch()).elseBranch())", "Block", () -> kind(((If) n.elseBranch()).elseBranch()));
            read("s.find(If.class).size()", "2", () -> s.find(If.class).size());
            read("n.thenBranch().parent() == n", "true", () -> n.thenBranch().parent() == n);
        }
        {
            If n = first(If.class, S("if (a) b();"), "if (a) b();");
            read("n.elseBranch()", "null", () -> n.elseBranch());
        }
        {
            Lambda n = first(Lambda.class, E("(a, b) -> { }"), "(a, b) -> { }");
            read("kind(n.body())", "Block", () -> kind(n.body()));
        }
        {
            JavaSource s = group(Variable.class, E("a instanceof final String t"), "a instanceof final String t");
            read("s.find(Variable.class)", "", () -> s.find(Variable.class));
        }
    }

    // ---------------------------------------------------------------- for、拡張 for、while、do

    private static void loops() {
        {
            String statement = "for (int i = 0, j = 1; i < 3; i++, j--) { }";
            For n = first(For.class, S(statement), statement);
            read("kinds(n.init())", "Variable Variable", () -> kinds(n.init()));
            read("n.init()", "i = 0 ~ j = 1", () -> n.init());
            read("((Variable) n.init().get(0)).type().name()", "int", () -> ((Variable) n.init().get(0)).type().name());
            read("n.condition()", "i < 3", () -> n.condition());
            read("n.update()", "i++ ~ j--", () -> n.update());
            read("kind(n.body())", "Block", () -> kind(n.body()));
        }
        {
            For n = first(For.class, S("for (i = 0; ; ) foo();"), "for (i = 0; ; ) foo();");
            read("kinds(n.init())", "Assignment", () -> kinds(n.init()));
            read("n.condition()", "null", () -> n.condition());
            read("n.update()", "", () -> n.update());
            read("n.body()", "foo();", () -> n.body());
        }
        {
            For n = first(For.class, S("for (var i = 0; ; ) foo();"), "for (var i = 0; ; ) foo();");
            read("kinds(n.init())", "Variable", () -> kinds(n.init()));
            read("((Variable) n.init().get(0)).name()", "i", () -> ((Variable) n.init().get(0)).name());
            read("((Variable) n.init().get(0)).type()", "null", () -> ((Variable) n.init().get(0)).type());
            read("((Variable) n.init().get(0)).initializer()", "0", () -> ((Variable) n.init().get(0)).initializer());
        }
        {
            String statement = "for (final String e : xs) foo();";
            JavaSource s = group(ForEach.class, S(statement), statement);
            ForEach n = first(s, ForEach.class);
            read("n.variableName()", "e", () -> n.variableName());
            read("n.variableType().name()", "String", () -> n.variableType().name());
            read("n.iterable()", "xs", () -> n.iterable());
            read("n.body()", "foo();", () -> n.body());
            read("s.find(For.class)", "", () -> s.find(For.class));
        }
        {
            ForEach n = first(ForEach.class, S("for (var e : xs) foo();"), "for (var e : xs) foo();");
            read("n.variableType()", "null", () -> n.variableType());
        }
        {
            While n = first(While.class, S("while (a) { }"), "while (a) { }");
            read("n.condition()", "a", () -> n.condition());
            read("kind(n.body())", "Block", () -> kind(n.body()));
        }
        {
            JavaSource s = group(DoWhile.class, S("do foo(); while (a);"), "do foo(); while (a);");
            DoWhile n = first(s, DoWhile.class);
            read("n.body()", "foo();", () -> n.body());
            read("n.condition()", "a", () -> n.condition());
            read("s.find(While.class)", "", () -> s.find(While.class));
        }
    }

    // ---------------------------------------------------------------- try、synchronized

    private static void tries() {
        {
            String statement = "try (R r = open(); var q = open2(); other) { a(); } catch (final A | b.B e) { } finally { c(); }";
            Try n = first(Try.class, S(statement), statement);
            read("n.resources()", "R r = open() ~ var q = open2() ~ other", () -> n.resources());
            read("n.block()", "{ a(); }", () -> n.block());
            read("n.catches().size()", "1", () -> n.catches().size());
            read("n.finallyBlock()", "{ c(); }", () -> n.finallyBlock());
            read("n.resources().get(0).name()", "r", () -> n.resources().get(0).name());
            read("n.resources().get(0).type().name()", "R", () -> n.resources().get(0).type().name());
            read("n.resources().get(0).initializer()", "open()", () -> n.resources().get(0).initializer());
            read("n.resources().get(1).name()", "q", () -> n.resources().get(1).name());
            read("n.resources().get(1).type()", "null", () -> n.resources().get(1).type());
            read("n.resources().get(2).name()", "other", () -> n.resources().get(2).name());
            read("n.resources().get(2).type()", "null", () -> n.resources().get(2).type());
            read("n.resources().get(2).initializer()", "null", () -> n.resources().get(2).initializer());
            read("n.catches().get(0).parameterName()", "e", () -> n.catches().get(0).parameterName());
            read("n.catches().get(0).exceptionTypes()", "A ~ b.B", () -> n.catches().get(0).exceptionTypes());
            read("n.catches().get(0).body()", "{ }", () -> n.catches().get(0).body());
        }
        {
            Try n = first(Try.class, S("try { } finally { }"), "try { } finally { }");
            read("n.resources()", "", () -> n.resources());
            read("n.catches()", "", () -> n.catches());
            read("n.finallyBlock()", "{ }", () -> n.finallyBlock());
        }
        {
            Synchronized n = first(Synchronized.class, S("synchronized (lock) { }"), "synchronized (lock) { }");
            read("n.lock()", "lock", () -> n.lock());
            read("n.body()", "{ }", () -> n.body());
        }
    }

    // ---------------------------------------------------------------- switch（文と式）

    private static void switches() {
        {
            String statement = "switch (v) { case 1: case 2: foo(); break; default: bar(); }";
            Switch n = first(Switch.class, S(statement), statement);
            read("n.selector()", "v", () -> n.selector());
            read("n.cases().size()", "2", () -> n.cases().size());
            read("n.cases().get(0).labels()", "1 ~ 2", () -> n.cases().get(0).labels());
            read("n.cases().get(0).isDefault()", "false", () -> n.cases().get(0).isDefault());
            read("n.cases().get(0).isArrow()", "false", () -> n.cases().get(0).isArrow());
            read("n.cases().get(0).statements()", "foo(); ~ break;", () -> n.cases().get(0).statements());
            read("n.cases().get(1).isDefault()", "true", () -> n.cases().get(1).isDefault());
            read("n.cases().get(1).labels()", "", () -> n.cases().get(1).labels());
            read("n.cases().get(1).statements()", "bar();", () -> n.cases().get(1).statements());
        }
        {
            String statement = "switch (v) { case 1, 2 -> foo(); default -> { bar(); } }";
            Switch n = first(Switch.class, S(statement), statement);
            read("n.cases().get(0).labels()", "1 ~ 2", () -> n.cases().get(0).labels());
            read("n.cases().get(0).isArrow()", "true", () -> n.cases().get(0).isArrow());
            read("kinds(n.cases().get(0).statements())", "ExpressionStatement",
                    () -> kinds(n.cases().get(0).statements()));
            read("n.cases().get(1).isDefault()", "true", () -> n.cases().get(1).isDefault());
            read("kinds(n.cases().get(1).statements())", "Block", () -> kinds(n.cases().get(1).statements()));
        }
        {
            String statement = "switch (v) { case 1: case 2: foo(); case 3: }";
            Switch n = first(Switch.class, S(statement), statement);
            read("n.cases().size()", "3", () -> n.cases().size());
            read("n.cases().get(0).statements()", "", () -> n.cases().get(0).statements());
            read("n.cases().get(0).isArrow()", "false", () -> n.cases().get(0).isArrow());
        }
        {
            Switch n = first(Switch.class, S("switch (v) { case 1 }"), "switch (v) { case 1 }");
            read("n.cases().size()", "1", () -> n.cases().size());
            read("n.cases().get(0).labels()", "1", () -> n.cases().get(0).labels());
            read("n.cases().get(0).statements()", "", () -> n.cases().get(0).statements());
        }
        {
            String statement = "switch (o) { case String t: foo(); break; }";
            Switch n = first(Switch.class, S(statement), statement);
            read("kinds(n.cases().get(0).labels())", "Type", () -> kinds(n.cases().get(0).labels()));
            read("n.cases().get(0).variableName()", "t", () -> n.cases().get(0).variableName());
        }
        {
            String statement = "switch (o) { case String t -> foo(); case Point(int a, int b) when a > 0 -> bar(); }";
            Switch n = first(Switch.class, S(statement), statement);
            read("kinds(n.cases().get(0).labels())", "MatchPattern", () -> kinds(n.cases().get(0).labels()));
            read("n.cases().get(0).variableName()", "null", () -> n.cases().get(0).variableName());
            read("((MatchPattern) n.cases().get(0).labels().get(0)).variableName()", "t",
                    () -> ((MatchPattern) n.cases().get(0).labels().get(0)).variableName());
            read("n.cases().get(0).guard()", "null", () -> n.cases().get(0).guard());
            read("n.cases().get(1).guard()", "a > 0", () -> n.cases().get(1).guard());
            read("((MatchPattern) n.cases().get(1).labels().get(0)).components()", "int a ~ int b",
                    () -> ((MatchPattern) n.cases().get(1).labels().get(0)).components());
        }
        {
            String statement = "switch (v) { case null -> foo(); case null, default -> bar(); }";
            Switch n = first(Switch.class, S(statement), statement);
            read("n.cases().get(0).hasNull()", "true", () -> n.cases().get(0).hasNull());
            read("kinds(n.cases().get(0).labels())", "Literal", () -> kinds(n.cases().get(0).labels()));
            read("n.cases().get(0).isDefault()", "false", () -> n.cases().get(0).isDefault());
            read("n.cases().get(1).hasNull()", "true", () -> n.cases().get(1).hasNull());
            read("n.cases().get(1).isDefault()", "true", () -> n.cases().get(1).isDefault());
            read("n.cases().get(1).labels()", "", () -> n.cases().get(1).labels());
        }
        {
            String statement = "switch (v) { case 1 -> foo(); };";
            JavaSource s = group(ExpressionStatement.class, S(statement), statement);
            ExpressionStatement n = first(s, ExpressionStatement.class);
            read("kind(n.expression())", "SwitchExpression", () -> kind(n.expression()));
            read("s.find(Switch.class)", "", () -> s.find(Switch.class));
        }
        {
            String member = "int t() { return switch (v) { case 1 -> 2; default -> { yield 3; } }; }";
            JavaSource s = group(SwitchExpression.class, C(member), member);
            SwitchExpression n = first(s, SwitchExpression.class);
            read("n.selector()", "v", () -> n.selector());
            read("n.cases().size()", "2", () -> n.cases().size());
            read("kinds(n.cases().get(0).statements())", "ExpressionStatement",
                    () -> kinds(n.cases().get(0).statements()));
            read("s.find(Yield.class).get(0).value()", "3", () -> s.find(Yield.class).get(0).value());
        }
    }

    // ---------------------------------------------------------------- return、throw、break、continue、assert、ラベル、空の文

    private static void jumps() {
        {
            Return n = first(Return.class, S("return;"), "return;");
            read("n.value()", "null", () -> n.value());
        }
        {
            Return n = first(Return.class, S("return a;"), "return a;");
            read("n.value()", "a", () -> n.value());
        }
        {
            Throw n = first(Throw.class, S("throw new E();"), "throw new E();");
            read("kind(n.value())", "ObjectCreation", () -> kind(n.value()));
        }
        {
            String statement = "outer: while (true) { break outer; }";
            Break n = first(Break.class, S(statement), statement);
            read("n.label()", "outer", () -> n.label());
        }
        {
            Break n = first(Break.class, S("while (true) { break; }"), "while (true) { break; }");
            read("n.label()", "null", () -> n.label());
        }
        {
            Continue n = first(Continue.class, S("while (true) { continue; }"), "while (true) { continue; }");
            read("n.label()", "null", () -> n.label());
        }
        {
            Assert n = first(Assert.class, S("assert a : b;"), "assert a : b;");
            read("n.condition()", "a", () -> n.condition());
            read("n.message()", "b", () -> n.message());
        }
        {
            Assert n = first(Assert.class, S("assert a;"), "assert a;");
            read("n.message()", "null", () -> n.message());
        }
        {
            String statement = "outer: while (true) { break outer; }";
            Labeled n = first(Labeled.class, S(statement), statement);
            read("n.label()", "outer", () -> n.label());
            read("kind(n.statement())", "While", () -> kind(n.statement()));
        }
        {
            JavaSource s = group(Empty.class, S(";"), ";");
            read("s.find(Empty.class).size()", "1", () -> s.find(Empty.class).size());
        }
    }

    // ---------------------------------------------------------------- 式と文の書き換え

    private static void rewrites() {
        edit("replaceWith: receiver goes too", S("x = obj.wrap(a);"), S("x = a;"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: parentheses for an operand", S("y = wrap(a + b) * 2;"), S("y = (a + b) * 2;"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: parentheses for a receiver", S("y = wrap(a + b).trim();"), S("y = (a + b).trim();"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none for a name or a member", S("y = wrap(a.b).trim();"), S("y = a.b.trim();"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none in an argument", S("use(wrap(a + b));"), S("use(a + b);"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none in an initializer", S("int v = wrap(a + b);"), S("int v = a + b;"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none on the right of an assignment", S("y = wrap(a + b);"), S("y = a + b;"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none in a condition", S("if (wrap(a || b)) { }"), S("if (a || b) { }"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none in an index", S("y = arr[wrap(i + 1)];"), S("y = arr[i + 1];"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: unary inside unary", S("y = -wrap(-z);"), S("y = -(-z);"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: statement stays a statement (call)", S("wrap(foo(1));"), S("foo(1);"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: statement stays a statement (increment)", S("wrap(i++);"), S("i++;"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: for update stays a statement expression", S("for (;; wrap(i++)) { }"), S("for (;; i++) { }"),
                s -> unwrap(call(s, "wrap")));
        edit("replaceWith: none in a for condition", S("for (; wrap(a);) { }"), S("for (; a;) { }"),
                s -> unwrap(call(s, "wrap")));
        {
            JavaSource s = JavaSource.parse(S("for (;; wrap(i)) { }"));
            throwsEx("replaceWith: a name cannot be a for update", UnsupportedOperationException.class,
                    () -> unwrap(call(s, "wrap")));
        }
        {
            JavaSource s = JavaSource.parse(S("for (wrap(i);;) { }"));
            throwsEx("replaceWith: a name cannot be a for init", UnsupportedOperationException.class,
                    () -> unwrap(call(s, "wrap")));
        }
        edit("replaceWith: nested calls, outer wins", S("y = wrap(wrap(a));"), S("y = wrap(a);"),
                s -> s.find(MethodCall.class, c -> c.name().equals("wrap")).forEach(c -> unwrap(c)));
        edit("replaceWith: edits inside are dropped", S("y = wrap(foo(1));"), S("y = foo(1);"), s -> {
            unwrap(call(s, "wrap"));
            call(s, "foo").rename("g");
        });
        {
            JavaSource s = JavaSource.parse(S("list.forEach(v -> wrap(v));"));
            throwsEx("replaceWith: lambda body", UnsupportedOperationException.class,
                    () -> unwrap(call(s, "wrap")));
        }
        edit("replaceWith: lambda body with a call", S("list.forEach(v -> wrap(foo(v)));"),
                S("list.forEach(v -> foo(v));"), s -> unwrap(call(s, "wrap")));
        {
            JavaSource s = JavaSource.parse(S("Runnable r = () -> wrap(x);"));
            throwsEx("replaceWith: a name cannot be a lambda body", UnsupportedOperationException.class,
                    () -> unwrap(call(s, "wrap")));
        }
        edit("replace: lambda body with a name (the workaround)", S("f = v -> wrap(v);"), S("f = v -> v;"), s -> {
            MethodCall c = call(s, "wrap");
            c.replace(c.arguments().get(0).text());
        });
        edit("replaceWith: a statement with its part", S("if (a) { b(); }"), S("{ b(); }"), s -> {
            If i = s.find(If.class).get(0);
            i.replaceWith(i.thenBranch());
        });

        edit("statement remove: the line goes", S("a();\n        b();"), S("b();"),
                s -> s.find(ExpressionStatement.class).get(0).remove());
        edit("statement remove: local variable", S("int v = 1;\n        b();"), S("b();"),
                s -> s.find(LocalVariable.class).get(0).remove());
        edit("statement remove: block written as a statement", S("{ a(); }\n        b();"), S("b();"),
                s -> s.find(Block.class).get(1).remove());
        edit("statement remove: body without braces", S("if (x) foo();"), S("if (x) {}"),
                s -> s.find(ExpressionStatement.class).get(0).remove());
        edit("statement remove: after else", S("if (x) { a(); } else b();"), S("if (x) { a(); }"),
                s -> s.find(ExpressionStatement.class).get(1).remove());
        edit("statement remove: middle of a line", S("if (x) { a(); b(); }"), S("if (x) { b(); }"),
                s -> s.find(ExpressionStatement.class).get(0).remove());
        edit("statement remove: arrow case of a switch statement",
                S("switch (v) { case 1 -> foo(); default -> bar(); }"),
                S("switch (v) { case 1 -> {} default -> bar(); }"),
                s -> s.find(ExpressionStatement.class).get(0).remove());

        edit("remove wins over replace: a statement", S("a();\n        b();"), S("b();"), s -> {
            Statement st = s.find(ExpressionStatement.class).get(0);
            st.remove();
            st.replace("c();");
        });
        edit("remove wins over replace: arrow case", S("switch (v) { case 1 -> foo(); default -> bar(); }"),
                S("switch (v) { case 1 -> {} default -> bar(); }"), s -> {
                    Statement st = s.find(ExpressionStatement.class).get(0);
                    st.remove();
                    st.replace("baz();");
                });
        edit("remove wins over replace: the only argument", S("use(wrap(a));"), S("use();"), s -> {
            MethodCall c = call(s, "wrap");
            c.replace("b");
            c.remove();
        });

        edit("insertBefore: new line", S("a();"), S("b();\n        a();"),
                s -> s.find(ExpressionStatement.class).get(0).insertBefore("b();"));
        edit("insertAfter: new line", S("a();"), S("a();\n        c();"),
                s -> s.find(ExpressionStatement.class).get(0).insertAfter("c();"));
        edit("insertBefore: middle of a line", S("if (x) { a(); b(); }"), S("if (x) { a(); c(); b(); }"),
                s -> s.find(ExpressionStatement.class).get(1).insertBefore("c();"));
        edit("insertBefore: under a colon case",
                S("switch (v) {\n        case 1:\n            foo();\n            break;\n        }"),
                S("switch (v) {\n        case 1:\n            bar();\n            foo();\n            break;\n        }"),
                s -> s.find(ExpressionStatement.class).get(0).insertBefore("bar();"));

        edit("expression remove: a statement", S("foo();\n        b();"), S("b();"),
                s -> call(s, "foo").remove());
        edit("expression remove: an argument", S("use(a, wrap(b), c);"), S("use(a, c);"),
                s -> call(s, "wrap").remove());
        edit("expression remove: an argument of new", S("y = new C(a, b);"), S("y = new C(a);"),
                s -> s.find(Name.class, n -> n.name().equals("b")).get(0).remove());

        edit("block insert: another block", S("if (x) {\n            a();\n        }"),
                S("if (x) {\n            s();\n            a();\n            e();\n        }"),
                s -> ((Block) s.find(If.class).get(0).thenBranch()).insertAtStart("s();").insertAtEnd("e();"));
        edit("block insert: empty block on one line", S("while (x) { }"), S("while (x) {\n            a();\n        }"),
                s -> ((Block) s.find(While.class).get(0).body()).insertAtStart("a();"));
        edit("block insert: lambda body", S("r = () -> {\n            a();\n        };"),
                S("r = () -> {\n            a();\n            b();\n        };"),
                s -> ((Block) s.find(Lambda.class).get(0).body()).insertAtEnd("b();"));
        edit("block insert: method body, mixed with MethodEdit", S("a();"), S("s();\n        a();\n        e();"), s -> {
            s.find(Block.class).get(0).insertAtStart("s();");
            s.methods("t").get(0).insertAtEnd("e();");
        });
        edit("block insert: CRLF and tabs",
                "class A {\r\n\tvoid t() {\r\n\t\tif (x) {\r\n\t\t\ta();\r\n\t\t}\r\n\t}\r\n}\r\n",
                "class A {\r\n\tvoid t() {\r\n\t\tif (x) {\r\n\t\t\ts();\r\n\t\t\ta();\r\n\t\t\te();\r\n\t\t}\r\n\t}\r\n}\r\n",
                s -> ((Block) s.find(If.class).get(0).thenBranch()).insertAtStart("s();").insertAtEnd("e();"));

        edit("call: rename", S("y = obj.bar(1) + bar(2);"), S("y = obj.qux(1) + qux(2);"),
                s -> s.find(MethodCall.class).forEach(c -> c.rename("qux")));
        edit("call: arguments", S("obj.bar(1, 2);"), S("obj.bar(z, 2, x);"),
                s -> call(s, "bar").addArgument("x").addArgument(0, "z").removeArgument(0));
        edit("call: new", S("y = new C(1);"), S("y = new C(1, 2);"),
                s -> s.find(ObjectCreation.class).get(0).addArgument("2"));
        edit("call: this(...)", "class A { A() { this(1); } }", "class A { A() { this(); } }",
                s -> s.find(ConstructorCall.class).get(0).removeArgument(0));
        edit("call: mixed with CallEdit", S("obj.bar(1);"), S("obj.qux(1, 9);"), s -> {
            call(s, "bar").rename("qux");
            s.calls("bar").get(0).addArgument("9");
        });

        {
            JavaSource s = JavaSource.parse(S("wrap(a);"));
            throwsEx("replaceWith: a name cannot be a statement", UnsupportedOperationException.class,
                    () -> unwrap(call(s, "wrap")));
        }
        {
            JavaSource s = JavaSource.parse(S("y = switch (v) { case 1 -> foo(); default -> bar(); };"));
            throwsEx("statement remove: arrow case of a switch expression", UnsupportedOperationException.class,
                    () -> s.find(ExpressionStatement.class).get(1).remove());
        }
        {
            JavaSource s = JavaSource.parse(S("a();"));
            throwsEx("statement remove: method body", UnsupportedOperationException.class,
                    () -> s.find(Block.class).get(0).remove());
            throwsEx("insertBefore: method body", UnsupportedOperationException.class,
                    () -> s.find(Block.class).get(0).insertBefore("b();"));
        }
        {
            JavaSource s = JavaSource.parse(S("try { a(); } finally { }"));
            throwsEx("statement remove: try block", UnsupportedOperationException.class,
                    () -> s.find(Try.class).get(0).block().remove());
        }
        {
            JavaSource s = JavaSource.parse(S("if (x) foo();"));
            throwsEx("insertBefore: body without braces", UnsupportedOperationException.class,
                    () -> s.find(ExpressionStatement.class).get(0).insertBefore("a();"));
            throwsEx("insertAfter: body without braces", UnsupportedOperationException.class,
                    () -> s.find(ExpressionStatement.class).get(0).insertAfter("a();"));
        }
        {
            JavaSource s = JavaSource.parse(S("switch (v) { case 1 -> foo(); }"));
            throwsEx("insertBefore: arrow case", UnsupportedOperationException.class,
                    () -> s.find(ExpressionStatement.class).get(0).insertBefore("a();"));
        }
        {
            JavaSource s = JavaSource.parse(S("int v = calc();"));
            throwsEx("expression remove: an initializer", UnsupportedOperationException.class,
                    () -> call(s, "calc").remove());
        }
        {
            JavaSource s = JavaSource.parse(S("y = a + b;"));
            throwsEx("expression remove: an operand", UnsupportedOperationException.class,
                    () -> s.find(Name.class, n -> n.name().equals("a")).get(0).remove());
        }
        {
            JavaSource s = JavaSource.parse(S("for (;; i++, j--) { }"));
            throwsEx("expression remove: a for update", UnsupportedOperationException.class,
                    () -> s.find(Unary.class).get(0).remove());
        }
        {
            JavaSource s = JavaSource.parse("enum E { A(1) }");
            throwsEx("expression remove: an enum constant argument", UnsupportedOperationException.class,
                    () -> s.find(Literal.class).get(0).remove());
        }
        {
            JavaSource s = JavaSource.parse(S("list.forEach(v -> wrap(v));"));
            throwsEx("expression remove: lambda body", UnsupportedOperationException.class,
                    () -> call(s, "wrap").remove());
        }
        {
            JavaSource s = JavaSource.parse("class A { A() { <T>this(1); } }");
            throwsEx("call: no edit for <T>this(...)", UnsupportedOperationException.class,
                    () -> s.find(ConstructorCall.class).get(0).addArgument("2"));
        }

        {
            JavaSource s = group(MethodCall.class, S("list.forEach(v -> wrap(v));"), "list.forEach(v -> wrap(v));");
            read("call(s, \"wrap\").statement()", "null", () -> call(s, "wrap").statement());
        }
        {
            JavaSource s = group(MethodCall.class, S("obj.bar(1);"), "obj.bar(1);");
            MethodCall n = first(s, MethodCall.class);
            read("n.edit() == s.calls().get(0)", "true", () -> n.edit() == s.calls().get(0));
        }
        {
            JavaSource s = group(ObjectCreation.class, E("new C(1)"), "new C(1)");
            ObjectCreation n = first(s, ObjectCreation.class);
            read("n.edit() == s.creations().get(0)", "true", () -> n.edit() == s.creations().get(0));
        }
        {
            ConstructorCall n = first(ConstructorCall.class, "class A { A() { <T>this(1); } }",
                    "class A { A() { <T>this(1); } }");
            read("n.edit()", "null", () -> n.edit());
        }
    }

    /** 名前が name の、最初のメソッド呼び出し。 */
    private static MethodCall call(JavaSource s, String name) {
        return s.find(MethodCall.class, c -> c.name().equals(name)).get(0);
    }

    /** 呼び出しを、その最初の実引数で置き換える。 */
    private static void unwrap(MethodCall c) {
        c.replaceWith(c.arguments().get(0));
    }

    // ---------------------------------------------------------------- 宣言と、ファイルの先頭

    private static void declarations() {
        {
            String src = "@P package a.b;\nimport static a.B.*;\nimport c.D;\n;\n"
                    + "@X public final class A<T extends B & C> extends S implements I, J permits K { }\ninterface Z { }\n";
            JavaSource s = group(CompilationUnit.class, src, src);
            CompilationUnit n = s.ast();
            read("n.packageDecl().name()", "a.b", () -> n.packageDecl().name());
            read("n.packageDecl().annotations()", "@P", () -> n.packageDecl().annotations());
            read("n.imports()", "import static a.B.*; ~ import c.D;", () -> n.imports());
            read("kinds(n.types())", "ClassDecl InterfaceDecl", () -> kinds(n.types()));
            read("n.imports().get(0).name()", "a.B", () -> n.imports().get(0).name());
            read("n.imports().get(0).isStatic()", "true", () -> n.imports().get(0).isStatic());
            read("n.imports().get(0).isOnDemand()", "true", () -> n.imports().get(0).isOnDemand());
            read("n.imports().get(1).name()", "c.D", () -> n.imports().get(1).name());
            read("n.imports().get(1).isStatic()", "false", () -> n.imports().get(1).isStatic());
            read("n.imports().get(1).isOnDemand()", "false", () -> n.imports().get(1).isOnDemand());
            ClassDecl c = (ClassDecl) n.types().get(0);
            read("c.text()", "@X public final class A<T extends B & C> extends S implements I, J permits K { }",
                    () -> c.text());
            read("c.name()", "A", () -> c.name());
            read("c.modifiers()", "public final", () -> c.modifiers());
            read("c.annotations()", "@X", () -> c.annotations());
            read("c.isPublic()", "true", () -> c.isPublic());
            read("c.isFinal()", "true", () -> c.isFinal());
            read("c.isStatic()", "false", () -> c.isStatic());
            read("c.hasModifier(\"final\")", "true", () -> c.hasModifier("final"));
            read("c.typeParameters()", "T extends B & C", () -> c.typeParameters());
            read("c.superclass()", "S", () -> c.superclass());
            read("c.interfaces()", "I ~ J", () -> c.interfaces());
            read("c.permits()", "K", () -> c.permits());
            read("c.members()", "", () -> c.members());
        }
        {
            JavaSource s = group(CompilationUnit.class, "class A { }", "class A { }");
            read("s.ast().packageDecl()", "null", () -> s.ast().packageDecl());
            read("s.ast().imports()", "", () -> s.ast().imports());
        }
        {
            String src = "public interface I<T> extends A, B permits C { int X = 1, Y[] = {2}; "
                    + "public default <U> void f(U u) throws E { } @O static int g() { return 1; } void h(); class N { } ; }";
            JavaSource s = group(InterfaceDecl.class, src, src);
            InterfaceDecl n = first(s, InterfaceDecl.class);
            read("n.extendsTypes()", "A ~ B", () -> n.extendsTypes());
            read("n.permits()", "C", () -> n.permits());
            read("kinds(n.members())", "FieldDecl MethodDecl MethodDecl MethodDecl ClassDecl", () -> kinds(n.members()));
            read("n.types()", "class N { }", () -> n.types());
            read("n.fields().get(0).names()", "X Y", () -> n.fields().get(0).names());
            read("n.fields().get(0).type().name()", "int", () -> n.fields().get(0).type().name());
            read("n.fields().get(0).variables().get(1).arrayDimensions()", "1",
                    () -> n.fields().get(0).variables().get(1).arrayDimensions());
            read("kind(n.fields().get(0).variables().get(1).initializer())", "ArrayInitializer",
                    () -> kind(n.fields().get(0).variables().get(1).initializer()));
            read("n.fields().get(0).edit() == s.fields().get(0)", "true", () -> n.fields().get(0).edit() == s.fields().get(0));
            List<MethodDecl> m = n.methods();
            read("m.get(0).text()", "public default <U> void f(U u) throws E { }", () -> m.get(0).text());
            read("m.get(0).name()", "f", () -> m.get(0).name());
            read("m.get(0).modifiers()", "public default", () -> m.get(0).modifiers());
            read("m.get(0).typeParameters()", "U", () -> m.get(0).typeParameters());
            read("m.get(0).thrown()", "E", () -> m.get(0).thrown());
            read("m.get(0).returnType().isVoid()", "true", () -> m.get(0).returnType().isVoid());
            read("m.get(0).body()", "{ }", () -> m.get(0).body());
            read("m.get(1).modifiers()", "static", () -> m.get(1).modifiers());
            read("m.get(1).annotations()", "@O", () -> m.get(1).annotations());
            read("m.get(1).isStatic()", "true", () -> m.get(1).isStatic());
            read("m.get(2).body()", "null", () -> m.get(2).body());
        }
        {
            String src = "enum E implements I { @X A(1) { void f() { } }, B, ; int x; E(int a) { } }";
            JavaSource s = group(EnumDecl.class, src, src);
            EnumDecl n = first(s, EnumDecl.class);
            read("n.interfaces()", "I", () -> n.interfaces());
            read("n.constants().size()", "2", () -> n.constants().size());
            read("kinds(n.members())", "FieldDecl ConstructorDecl", () -> kinds(n.members()));
            read("n.constructors().get(0).name()", "E", () -> n.constructors().get(0).name());
            read("n.constants().get(0).name()", "A", () -> n.constants().get(0).name());
            read("n.constants().get(0).arguments()", "1", () -> n.constants().get(0).arguments());
            read("kinds(n.constants().get(0).members())", "MethodDecl", () -> kinds(n.constants().get(0).members()));
            read("n.constants().get(0).annotations()", "@X", () -> n.constants().get(0).annotations());
            read("n.constants().get(1).name()", "B", () -> n.constants().get(1).name());
            read("n.constants().get(1).members()", "", () -> n.constants().get(1).members());
        }
        {
            EnumDecl n = first(EnumDecl.class, "enum E { A, B }", "enum E { A, B }");
            read("n.members()", "", () -> n.members());
            read("n.constants().size()", "2", () -> n.constants().size());
        }
        {
            String src = "public record P<T>(@X int a, String... b) implements I { public P { } P(int a) { this(a, null); } "
                    + "static int s; void f() { } }";
            JavaSource s = group(RecordDecl.class, src, src);
            RecordDecl n = first(s, RecordDecl.class);
            read("n.components()", "@X int a ~ String... b", () -> n.components());
            read("n.interfaces()", "I", () -> n.interfaces());
            read("n.typeParameters()", "T", () -> n.typeParameters());
            read("kinds(n.members())", "ConstructorDecl ConstructorDecl FieldDecl MethodDecl", () -> kinds(n.members()));
            List<ConstructorDecl> k = n.constructors();
            read("k.get(0).isCompact()", "true", () -> k.get(0).isCompact());
            read("k.get(0).name()", "P", () -> k.get(0).name());
            read("k.get(0).modifiers()", "public", () -> k.get(0).modifiers());
            read("k.get(0).parameters()", "", () -> k.get(0).parameters());
            read("k.get(0).body()", "{ }", () -> k.get(0).body());
            read("k.get(0).edit()", "null", () -> k.get(0).edit());
            read("k.get(1).isCompact()", "false", () -> k.get(1).isCompact());
            read("k.get(1).edit() == s.constructors().get(0)", "true", () -> k.get(1).edit() == s.constructors().get(0));
        }
        {
            String src = "@interface Ann { String value() default \"x\"; int[] nums() default {1, 2}; "
                    + "Other o() default @Other(1); int K = 1; class N { } ; }";
            JavaSource s = group(AnnotationDecl.class, src, src);
            AnnotationDecl n = first(s, AnnotationDecl.class);
            read("n.name()", "Ann", () -> n.name());
            read("kinds(n.members())", "AnnotationMember AnnotationMember AnnotationMember FieldDecl ClassDecl",
                    () -> kinds(n.members()));
            List<AnnotationMember> a = s.find(AnnotationMember.class);
            read("a.get(0).name()", "value", () -> a.get(0).name());
            read("a.get(0).type().name()", "String", () -> a.get(0).type().name());
            read("a.get(0).defaultValue()", "\"x\"", () -> a.get(0).defaultValue());
            read("kind(a.get(1).defaultValue())", "ArrayInitializer", () -> kind(a.get(1).defaultValue()));
            read("kind(a.get(2).defaultValue())", "Annotation", () -> kind(a.get(2).defaultValue()));
            read("n.fields().get(0).names()", "K", () -> n.fields().get(0).names());
            read("n.fields().get(0).edit()", "null", () -> n.fields().get(0).edit());
        }
        {
            String src = "class A { static { } { } ; public static <T> T f(final T a, int... b) throws E, x.F { return a; } "
                    + "abstract int g()[]; <T> A(T t) { } private int a = 1, b[]; @X(1) void h(A this, int x) { } }";
            JavaSource s = group(ClassDecl.class, src, src);
            ClassDecl n = first(s, ClassDecl.class);
            read("kinds(n.members())", "Initializer Initializer MethodDecl MethodDecl ConstructorDecl FieldDecl MethodDecl",
                    () -> kinds(n.members()));
            read("n.members().get(0).isStatic()", "true", () -> n.members().get(0).isStatic());
            read("((Initializer) n.members().get(0)).body()", "{ }", () -> ((Initializer) n.members().get(0)).body());
            read("n.members().get(1).isStatic()", "false", () -> n.members().get(1).isStatic());
            List<MethodDecl> m = n.methods();
            read("m.get(0).text()", "public static <T> T f(final T a, int... b) throws E, x.F { return a; }",
                    () -> m.get(0).text());
            read("m.get(0).modifiers()", "public static", () -> m.get(0).modifiers());
            read("m.get(0).typeParameters()", "T", () -> m.get(0).typeParameters());
            read("m.get(0).returnType().name()", "T", () -> m.get(0).returnType().name());
            read("m.get(0).parameters()", "final T a ~ int... b", () -> m.get(0).parameters());
            read("m.get(0).thrown()", "E ~ x.F", () -> m.get(0).thrown());
            read("kinds(m.get(0).body().statements())", "Return", () -> kinds(m.get(0).body().statements()));
            read("m.get(0).edit() == s.methods(\"f\").get(0)", "true", () -> m.get(0).edit() == s.methods("f").get(0));
            read("m.get(1).isAbstract()", "true", () -> m.get(1).isAbstract());
            read("m.get(1).body()", "null", () -> m.get(1).body());
            read("m.get(1).returnType().name()", "int", () -> m.get(1).returnType().name());
            read("m.get(2).parameters()", "int x", () -> m.get(2).parameters());
            read("m.get(2).annotations()", "@X(1)", () -> m.get(2).annotations());
            read("n.constructors().get(0).name()", "A", () -> n.constructors().get(0).name());
            read("n.constructors().get(0).typeParameters()", "T", () -> n.constructors().get(0).typeParameters());
            read("n.constructors().get(0).parameters()", "T t", () -> n.constructors().get(0).parameters());
            read("n.constructors().get(0).isCompact()", "false", () -> n.constructors().get(0).isCompact());
            read("n.fields().get(0).isPrivate()", "true", () -> n.fields().get(0).isPrivate());
            read("n.fields().get(0).names()", "a b", () -> n.fields().get(0).names());
            read("n.fields().get(0).variables().get(0).initializer()", "1",
                    () -> n.fields().get(0).variables().get(0).initializer());
            read("n.fields().get(0).variables().get(0).type() == n.fields().get(0).type()", "true",
                    () -> n.fields().get(0).variables().get(0).type() == n.fields().get(0).type());
        }
        {
            String src = "class A { class B { } void t() { class L { } Object o = new Object() { int f; void g() { } }; } }";
            JavaSource s = group(ClassDecl.class, src, src);
            ClassDecl n = first(s, ClassDecl.class);
            read("n.types()", "class B { }", () -> n.types());
            read("s.find(ClassDecl.class).size()", "3", () -> s.find(ClassDecl.class).size());
            read("s.find(LocalTypeStatement.class).get(0).declaration().name()", "L",
                    () -> s.find(LocalTypeStatement.class).get(0).declaration().name());
            read("s.find(ObjectCreation.class).get(0).hasBody()", "true", () -> s.find(ObjectCreation.class).get(0).hasBody());
            read("kinds(s.find(ObjectCreation.class).get(0).members())", "FieldDecl MethodDecl",
                    () -> kinds(s.find(ObjectCreation.class).get(0).members()));
        }
        {
            String src = "class A { void t() { Runnable r = new Runnable() { public void run() { foo(); } }; } }";
            MethodCall n = first(MethodCall.class, src, src);
            read("n.enclosing(MethodDecl.class).name()", "run", () -> n.enclosing(MethodDecl.class).name());
            read("n.enclosing(ClassDecl.class).name()", "A", () -> n.enclosing(ClassDecl.class).name());
            read("kind(n.enclosing(ObjectCreation.class))", "ObjectCreation", () -> kind(n.enclosing(ObjectCreation.class)));
        }
        {
            String src = "class A { void t() { r = () -> { foo(); }; } }";
            MethodCall n = first(MethodCall.class, src, src);
            read("n.enclosing(MethodDecl.class).name()", "t", () -> n.enclosing(MethodDecl.class).name());
            read("kind(n.enclosing(Lambda.class))", "Lambda", () -> kind(n.enclosing(Lambda.class)));
        }
    }

    // ---------------------------------------------------------------- 宣言まわりの書き換え

    private static void declarationRewrites() {
        // remove
        edit("decl remove: method with modifiers and doc",
                "class A {\n    /** doc */\n    @Deprecated\n    public static void target() {\n    }\n\n    void keep() {\n    }\n}\n",
                "class A {\n\n    void keep() {\n    }\n}\n",
                s -> s.find(MethodDecl.class).get(0).remove());
        edit("decl remove: field",
                "class A {\n    /** doc */\n    private int x;\n    int y;\n}\n",
                "class A {\n    int y;\n}\n",
                s -> s.find(FieldDecl.class).get(0).remove());
        edit("decl remove: nested type with doc",
                "class A {\n    int x;\n\n    /** doc */\n    @X\n    static class B {\n    }\n\n    int y;\n}\n",
                "class A {\n    int x;\n\n    int y;\n}\n",
                s -> s.find(ClassDecl.class).get(1).remove());
        edit("decl remove: top-level type",
                "class A { }\n\n/** doc */\npublic class B { }\n",
                "class A { }\n",
                s -> s.find(ClassDecl.class).get(1).remove());
        edit("decl remove: local type",
                S("a();\n        class L {\n        }\n        b();"),
                S("a();\n        b();"),
                s -> s.find(ClassDecl.class).get(1).remove());

        // ローカルな型の文は、宣言（ClassDecl）と同じに動く（Javadoc の前に入れ、Javadoc ごと消す）
        String local = S("a();\n        /** d */\n        class L {\n        }\n        b();");
        String localInserted = S("a();\n        int q = 0;\n        /** d */\n        class L {\n        }\n        b();");
        String localRemoved = S("a();\n        b();");
        edit("local type statement insertBefore: above the Javadoc", local, localInserted,
                s -> s.find(LocalTypeStatement.class).get(0).insertBefore("int q = 0;"));
        edit("local type decl insertBefore: above the Javadoc", local, localInserted,
                s -> s.find(LocalTypeStatement.class).get(0).declaration().insertBefore("int q = 0;"));
        edit("local type statement remove: with the Javadoc", local, localRemoved,
                s -> s.find(LocalTypeStatement.class).get(0).remove());
        edit("local type decl remove: with the Javadoc", local, localRemoved,
                s -> s.find(LocalTypeStatement.class).get(0).declaration().remove());
        edit("local type statement insertAfter", local,
                S("a();\n        /** d */\n        class L {\n        }\n        int q = 0;\n        b();"),
                s -> s.find(LocalTypeStatement.class).get(0).insertAfter("int q = 0;"));
        edit("local type statement remove, then replace: still removed", local, localRemoved, s -> {
            LocalTypeStatement l = s.find(LocalTypeStatement.class).get(0);
            l.remove();
            l.replace("x();");
        });
        edit("local type statement replace, then remove: removed", local, localRemoved, s -> {
            LocalTypeStatement l = s.find(LocalTypeStatement.class).get(0);
            l.replace("x();");
            l.remove();
        });
        edit("local type statement and decl remove together", local, localRemoved, s -> {
            LocalTypeStatement l = s.find(LocalTypeStatement.class).get(0);
            l.remove();
            l.declaration().remove();
        });
        edit("local type statement insertBefore and remove", local,
                S("a();\n        int q = 0;\n        b();"), s -> {
            LocalTypeStatement l = s.find(LocalTypeStatement.class).get(0);
            l.insertBefore("int q = 0;");
            l.remove();
        });
        edit("local type statement without Javadoc: insertBefore, insertAfter",
                S("a();\n        class L {\n        }\n        b();"),
                S("a();\n        int p = 0;\n        class L {\n        }\n        int q = 0;\n        b();"), s -> {
            LocalTypeStatement l = s.find(LocalTypeStatement.class).get(0);
            l.insertBefore("int p = 0;");
            l.insertAfter("int q = 0;");
        });
        edit("local type statement without Javadoc: remove",
                S("a();\n        class L {\n        }\n        b();"), S("a();\n        b();"),
                s -> s.find(LocalTypeStatement.class).get(0).remove());
        edit("decl remove: initializer",
                "class A {\n    static {\n        init();\n    }\n\n    int x;\n}\n",
                "class A {\n\n    int x;\n}\n",
                s -> s.find(Initializer.class).get(0).remove());
        edit("decl remove: compact constructor",
                "record P(int a) {\n    public P {\n    }\n\n    void f() { }\n}\n",
                "record P(int a) {\n\n    void f() { }\n}\n",
                s -> s.find(ConstructorDecl.class).get(0).remove());
        edit("decl remove: constant in an annotation type",
                "@interface Ann {\n    int K = 1;\n    String value();\n}\n",
                "@interface Ann {\n    String value();\n}\n",
                s -> s.find(FieldDecl.class).get(0).remove());
        edit("decl remove: CRLF and tabs",
                "class A {\r\n\tint x;\r\n\r\n\t/** doc */\r\n\tstatic class B {\r\n\t}\r\n\r\n\tint y;\r\n}\r\n",
                "class A {\r\n\tint x;\r\n\r\n\tint y;\r\n}\r\n",
                s -> s.find(ClassDecl.class).get(1).remove());
        edit("decl remove: wins over an edit by MethodEdit",
                "class A {\n    void f() {\n    }\n\n    int y;\n}\n",
                "class A {\n\n    int y;\n}\n",
                s -> {
                    s.find(MethodDecl.class).get(0).remove();
                    s.methods("f").get(0).rename("g");
                });
        edit("decl remove: first type of the file, with its doc",
                "/** doc */\nclass A { }\n\nclass B { }\n",
                "class B { }\n",
                s -> s.find(ClassDecl.class).get(0).remove());
        edit("decl remove: first type of the file",
                "class A { }\n\nclass B { }\n",
                "class B { }\n",
                s -> s.find(ClassDecl.class).get(0).remove());
        edit("decl remove: a header comment apart stays",
                "// Copyright\n\n/** doc */\nclass A { }\n\nclass B { }\n",
                "// Copyright\n\nclass B { }\n",
                s -> s.find(ClassDecl.class).get(0).remove());
        edit("decl remove: the only type",
                "/** doc */\nclass A { }\n",
                "",
                s -> s.find(ClassDecl.class).get(0).remove());
        edit("decl remove: wins over replace",
                "class A { void f() { } int y; }\n",
                "class A {  int y; }\n",
                s -> {
                    MethodDecl m = s.find(MethodDecl.class).get(0);
                    m.replace("void g() { }");
                    m.remove();
                });

        // insertBefore / insertAfter
        edit("decl insertBefore: above the doc",
                "class A {\n    /** doc */\n    void f() {\n    }\n}\n",
                "class A {\n    int added;\n    /** doc */\n    void f() {\n    }\n}\n",
                s -> s.find(MethodDecl.class).get(0).insertBefore("int added;"));
        edit("decl insertBefore: several lines",
                "class A {\n    /** doc */\n    void f() {\n    }\n}\n",
                "class A {\n    void added() {\n        go();\n    }\n    /** doc */\n    void f() {\n    }\n}\n",
                s -> s.find(MethodDecl.class).get(0).insertBefore("void added() {\n    go();\n}"));
        edit("decl insertBefore: below a comment apart",
                "class A {\n    // section\n\n    void f() {\n    }\n}\n",
                "class A {\n    // section\n\n    int added;\n    void f() {\n    }\n}\n",
                s -> s.find(MethodDecl.class).get(0).insertBefore("int added;"));
        edit("decl insertBefore: below a detached comment",
                "class A {\n    // --- section\n    void f() {\n    }\n}\n",
                "class A {\n    // --- section\n    int added;\n    void f() {\n    }\n}\n",
                s -> {
                    s.detachComments(c -> c.startsWith("// ---"));
                    s.find(MethodDecl.class).get(0).insertBefore("int added;");
                });
        edit("decl insertBefore: CRLF and tabs",
                "class A {\r\n\t/** doc */\r\n\tvoid f() {\r\n\t}\r\n}\r\n",
                "class A {\r\n\tint added;\r\n\t/** doc */\r\n\tvoid f() {\r\n\t}\r\n}\r\n",
                s -> s.find(MethodDecl.class).get(0).insertBefore("int added;"));
        edit("decl insertBefore: a type",
                "class A { }\n\n/** doc */\nclass B { }\n",
                "class A { }\n\nclass C { }\n/** doc */\nclass B { }\n",
                s -> s.find(ClassDecl.class).get(1).insertBefore("class C { }"));
        edit("decl insertBefore: first type of the file",
                "/** doc */\nclass A { }\n",
                "class C { }\n/** doc */\nclass A { }\n",
                s -> s.find(ClassDecl.class).get(0).insertBefore("class C { }"));
        edit("decl insertBefore then remove: type",
                "class A {\n    int x;\n\n    static class B { }\n}\n",
                "class A {\n    int x;\n\n    int z;\n}\n",
                s -> {
                    ClassDecl c = s.find(ClassDecl.class).get(1);
                    c.insertBefore("int z;");
                    c.remove();
                });
        edit("decl insertBefore then remove: method with doc",
                "class A {\n    int x;\n\n    /** doc */\n    void f() {\n    }\n}\n",
                "class A {\n    int x;\n\n    int z;\n}\n",
                s -> {
                    MethodDecl m = s.find(MethodDecl.class).get(0);
                    m.insertBefore("int z;");
                    m.remove();
                });
        edit("decl insertBefore then remove: field",
                "class A {\n    int x;\n\n    int y;\n}\n",
                "class A {\n    int x;\n\n    int z;\n}\n",
                s -> {
                    FieldDecl f = s.find(FieldDecl.class).get(1);
                    f.insertBefore("int z;");
                    f.remove();
                });
        edit("decl remove then insertBefore: type",
                "class A {\n    int x;\n\n    static class B { }\n}\n",
                "class A {\n    int x;\n\n    int z;\n}\n",
                s -> {
                    ClassDecl c = s.find(ClassDecl.class).get(1);
                    c.remove();
                    c.insertBefore("int z;");
                });
        edit("decl remove then insertBefore: method with doc",
                "class A {\n    int x;\n\n    /** doc */\n    void f() {\n    }\n}\n",
                "class A {\n    int x;\n\n    int z;\n}\n",
                s -> {
                    MethodDecl m = s.find(MethodDecl.class).get(0);
                    m.remove();
                    m.insertBefore("int z;");
                });
        edit("decl insertBefore then remove: first type of the file",
                "class A { }\n\nclass B { }\n",
                "class Z { }\nclass B { }\n",
                s -> {
                    ClassDecl c = s.find(ClassDecl.class).get(0);
                    c.insertBefore("class Z { }");
                    c.remove();
                });
        edit("decl insertAfter: after the line comment",
                "class A {\n    int x; // keep\n}\n",
                "class A {\n    int x; // keep\n    int y;\n}\n",
                s -> s.find(FieldDecl.class).get(0).insertAfter("int y;"));

        // メソッドとコンストラクタの種類ごとの編集
        edit("method decl: rename, parameter, body",
                "class A {\n    void calc(int a) {\n    }\n}\n",
                "class A {\n    void compute(int a, int b) {\n        go();\n    }\n}\n",
                s -> s.find(MethodDecl.class).get(0).rename("compute").addParameter("int b").insertAtStart("go();"));
        edit("method decl: mixed with MethodEdit",
                "class A {\n    void f(int a) {\n    }\n}\n",
                "class A {\n    void g() {\n    }\n}\n",
                s -> {
                    s.find(MethodDecl.class).get(0).rename("g");
                    s.methods("f").get(0).removeParameter(0);
                });
        edit("method decl: insertBefore and insertAtStart",
                "class A {\n    void f() {\n    }\n}\n",
                "class A {\n    int x;\n    void f() {\n        go();\n    }\n}\n",
                s -> s.find(MethodDecl.class).get(0).insertAtStart("go();").insertBefore("int x;"));
        edit("constructor decl: parameter",
                "class A {\n    A(int a) {\n    }\n}\n",
                "class A {\n    A() { init(); }\n}\n",
                s -> s.find(ConstructorDecl.class).get(0).removeParameter(0).replaceBody("{ init(); }"));

        // import とアノテーション
        edit("import remove: second",
                "import a.B;\nimport c.D;\n\nclass A { }\n",
                "import a.B;\n\nclass A { }\n",
                s -> s.find(ImportDecl.class).get(1).remove());
        edit("import remove: first line of the file",
                "import a.B;\nimport c.D;\n\nclass A { }\n",
                "import c.D;\n\nclass A { }\n",
                s -> s.find(ImportDecl.class).get(0).remove());
        edit("import remove: after the package",
                "package p;\n\nimport a.B;\nimport c.D;\n\nclass A { }\n",
                "package p;\n\nimport c.D;\n\nclass A { }\n",
                s -> s.find(ImportDecl.class).get(0).remove());
        edit("import insertAfter",
                "import a.B;\n\nclass A { }\n",
                "import a.B;\nimport c.D;\n\nclass A { }\n",
                s -> s.find(ImportDecl.class).get(0).insertAfter("import c.D;"));
        edit("import insertBefore",
                "import a.B;\n\nclass A { }\n",
                "import c.D;\nimport a.B;\n\nclass A { }\n",
                s -> s.find(ImportDecl.class).get(0).insertBefore("import c.D;"));
        edit("annotation remove: its own line",
                "class A {\n    @Deprecated\n    void f() { }\n\n    @X void g() { }\n}\n",
                "class A {\n    void f() { }\n\n    @X void g() { }\n}\n",
                s -> s.find(Annotation.class).get(0).remove());
        edit("annotation remove: same line",
                "class A {\n    @Deprecated\n    void f() { }\n\n    @X void g() { }\n}\n",
                "class A {\n    @Deprecated\n    void f() { }\n\n    void g() { }\n}\n",
                s -> s.find(Annotation.class).get(1).remove());
        edit("annotation remove: the outer one with annotation values",
                "class A {\n    @A({@B, @C})\n    void f() { }\n}\n",
                "class A {\n    void f() { }\n}\n",
                s -> s.find(Annotation.class).get(0).remove());
        for (String value : new String[] {"@A({@B, @C})", "@A(x = @B)", "@A(@B)"}) {
            JavaSource s = JavaSource.parse("class A {\n    " + value + "\n    void f() { }\n}\n");
            throwsEx("annotation remove: an element value in " + value, UnsupportedOperationException.class,
                    () -> s.find(Annotation.class, a -> a.name().equals("B")).get(0).remove());
        }

        // 止める場面
        {
            JavaSource s = JavaSource.parse("@interface Ann { String value(); }");
            throwsEx("decl remove: annotation member", UnsupportedOperationException.class,
                    () -> s.find(AnnotationMember.class).get(0).remove());
        }
        {
            JavaSource s = JavaSource.parse("enum E { A, B }");
            throwsEx("decl remove: enum constant", UnsupportedOperationException.class,
                    () -> s.find(EnumConstant.class).get(0).remove());
        }
        {
            JavaSource s = JavaSource.parse("package p;\nclass A { }\n");
            throwsEx("decl remove: package", UnsupportedOperationException.class,
                    () -> s.ast().packageDecl().remove());
        }
        {
            JavaSource s = JavaSource.parse("record P(int a) { public P { } }");
            throwsEx("constructor decl: compact has no parameters to edit", UnsupportedOperationException.class,
                    () -> s.find(ConstructorDecl.class).get(0).addParameter("int b"));
            throwsEx("constructor decl: compact insertAtStart", UnsupportedOperationException.class,
                    () -> s.find(ConstructorDecl.class).get(0).insertAtStart("x();"));
        }
        edit("constructor decl: compact body through its block",
                "record P(int a) {\n    public P {\n    }\n}\n",
                "record P(int a) {\n    public P {\n        x();\n    }\n}\n",
                s -> s.find(ConstructorDecl.class).get(0).body().insertAtStart("x();"));
    }

    // ---------------------------------------------------------------- 変わった形のファイル

    private static void unusualFiles() {
        {
            JavaSource s = group(CompilationUnit.class, "", "");
            read("s.ast().text()", "", () -> s.ast().text());
            read("s.find(AstNode.class)", "", () -> s.find(AstNode.class));
            read("s.ast().types()", "", () -> s.ast().types());
            read("s.ast().packageDecl()", "null", () -> s.ast().packageDecl());
        }
        {
            JavaSource s = group(CompilationUnit.class, "// only a comment\n", "// only a comment\\n");
            read("s.find(AstNode.class)", "", () -> s.find(AstNode.class));
            read("s.text()", "// only a comment\n", () -> s.text());
        }
        {
            JavaSource s = group(CompilationUnit.class, "@Deprecated package a.b;\n", "@Deprecated package a.b;\\n");
            read("s.ast().packageDecl().name()", "a.b", () -> s.ast().packageDecl().name());
            read("s.ast().packageDecl().annotations()", "@Deprecated", () -> s.ast().packageDecl().annotations());
            read("s.ast().types()", "", () -> s.ast().types());
        }
        {
            JavaSource s = group(CompilationUnit.class, "module a.b { requires c; }\n", "module a.b { requires c; }\\n");
            read("s.ast().types()", "", () -> s.ast().types());
            read("s.ast().imports()", "", () -> s.ast().imports());
        }
        {
            JavaSource s = group(CompilationUnit.class, "import a.B;\nmodule a.b { }\n", "import a.B;\\nmodule a.b { }\\n");
            read("s.ast().imports()", "import a.B;", () -> s.ast().imports());
        }
    }

    // ---------------------------------------------------------------- すべての構文と、抜けとつじつま

    /** 抽象でない構文のクラスすべて（65 個）。 */
    private static final List<Class<? extends AstNode>> CONCRETE_CLASSES = java.util.Arrays.asList(
            // 共通とファイルの先頭
            CompilationUnit.class, PackageDecl.class, ImportDecl.class, Type.class, TypeParameter.class, Annotation.class,
            Parameter.class, Variable.class,
            // 宣言
            ClassDecl.class, InterfaceDecl.class, EnumDecl.class, RecordDecl.class, AnnotationDecl.class, MethodDecl.class,
            ConstructorDecl.class, FieldDecl.class, Initializer.class, EnumConstant.class, AnnotationMember.class,
            // 文
            Block.class, LocalVariable.class, LocalTypeStatement.class, ExpressionStatement.class, If.class, For.class,
            ForEach.class, While.class, DoWhile.class, Try.class, Switch.class, Synchronized.class, Return.class,
            Throw.class, Yield.class, Break.class, Continue.class, Assert.class, Labeled.class, Empty.class,
            // 文の部品
            CatchClause.class, Resource.class, SwitchCase.class,
            // 式
            MethodCall.class, ConstructorCall.class, ObjectCreation.class, ArrayCreation.class, ArrayInitializer.class,
            Name.class, FieldAccess.class, This.class, Super.class, Literal.class, ClassLiteral.class, Parenthesized.class,
            ArrayAccess.class, Unary.class, Binary.class, Assignment.class, InstanceOf.class, Conditional.class, Cast.class,
            Lambda.class, MethodReference.class, SwitchExpression.class,
            // 式の部品
            MatchPattern.class);

    private static void allSyntax() {
        java.nio.file.Path file = java.nio.file.Paths.get("src/test/resources/ast/AllSyntax.java");
        JavaSource all = JavaSource.parse(file);

        // 1. 文法の種類がすべて現れる
        java.util.Set<Class<?>> seen = new java.util.HashSet<>();
        collectContextClasses(all.tree(), seen);
        List<Class<?>> required = new ArrayList<>();
        for (Class<?> c : JavaParser.class.getDeclaredClasses()) {
            if (JavaParser.ExpressionContext.class.isAssignableFrom(c) && c != JavaParser.ExpressionContext.class) {
                required.add(c);
            }
        }
        eq("all syntax: 14 kinds of expressions in the grammar", "14", str(required.size()));
        required.addAll(java.util.Arrays.asList(
                JavaParser.MethodDeclarationContext.class, JavaParser.GenericMethodDeclarationContext.class,
                JavaParser.FieldDeclarationContext.class, JavaParser.ConstructorDeclarationContext.class,
                JavaParser.GenericConstructorDeclarationContext.class, JavaParser.CompactConstructorDeclarationContext.class,
                JavaParser.ConstDeclarationContext.class, JavaParser.InterfaceMethodDeclarationContext.class,
                JavaParser.GenericInterfaceMethodDeclarationContext.class, JavaParser.AnnotationMethodRestContext.class,
                JavaParser.AnnotationConstantRestContext.class, JavaParser.ClassDeclarationContext.class,
                JavaParser.InterfaceDeclarationContext.class, JavaParser.EnumDeclarationContext.class,
                JavaParser.RecordDeclarationContext.class, JavaParser.AnnotationTypeDeclarationContext.class,
                JavaParser.LocalTypeDeclarationContext.class, JavaParser.EnumConstantContext.class));
        List<String> missing = new ArrayList<>();
        for (Class<?> c : required) {
            if (!seen.contains(c)) {
                missing.add(c.getSimpleName());
            }
        }
        eq("all syntax: every kind of grammar node appears", "", str(missing));

        // 2. 抽象でないクラスがすべて 1 回以上見つかる
        eq("all syntax: 65 concrete classes", "65", str(CONCRETE_CLASSES.size()));
        List<String> notFound = new ArrayList<>();
        for (Class<? extends AstNode> c : CONCRETE_CLASSES) {
            boolean found = c == CompilationUnit.class ? all.ast() != null : !all.find(c).isEmpty();
            if (!found) {
                notFound.add(c.getSimpleName());
            }
        }
        eq("all syntax: every concrete class is found", "", str(notFound));

        // 3. 形の違うものがそろっている
        group(AstNode.class, "", "AllSyntax.java");
        read("all.find(Try.class, t -> t.resources().isEmpty()).isEmpty()", "false",
                () -> all.find(Try.class, t -> t.resources().isEmpty()).isEmpty());
        read("all.find(Try.class, t -> !t.resources().isEmpty()).isEmpty()", "false",
                () -> all.find(Try.class, t -> !t.resources().isEmpty()).isEmpty());
        read("all.find(SwitchCase.class, c -> c.node().is(JavaParser.SwitchBlockStatementGroupContext.class)).isEmpty()",
                "false", () -> all.find(SwitchCase.class,
                        c -> c.node().is(JavaParser.SwitchBlockStatementGroupContext.class)).isEmpty());
        read("all.find(SwitchCase.class, c -> c.isArrow()).isEmpty()", "false",
                () -> all.find(SwitchCase.class, c -> c.isArrow()).isEmpty());
        read("all.find(SwitchCase.class, c -> c.hasNull()).isEmpty()", "false",
                () -> all.find(SwitchCase.class, c -> c.hasNull()).isEmpty());
        read("all.find(SwitchCase.class, c -> c.variableName() != null).isEmpty()", "false",
                () -> all.find(SwitchCase.class, c -> c.variableName() != null).isEmpty());
        read("all.find(Switch.class, w -> w.cases().get(0).isArrow()).isEmpty()", "false",
                () -> all.find(Switch.class, w -> !w.cases().isEmpty() && w.cases().get(0).isArrow()).isEmpty());
        read("all.find(Switch.class, w -> !w.cases().get(0).isArrow()).isEmpty()", "false",
                () -> all.find(Switch.class, w -> !w.cases().isEmpty() && !w.cases().get(0).isArrow()).isEmpty());
        read("all.find(ConstructorDecl.class, k -> k.isCompact()).isEmpty()", "false",
                () -> all.find(ConstructorDecl.class, k -> k.isCompact()).isEmpty());
        read("all.find(MethodCall.class, c -> c.isQualifiedSuper()).isEmpty()", "false",
                () -> all.find(MethodCall.class, c -> c.isQualifiedSuper()).isEmpty());
        read("all.find(ObjectCreation.class, c -> c.type() == null).isEmpty()", "false",
                () -> all.find(ObjectCreation.class, c -> c.type() == null).isEmpty());
        read("all.find(InstanceOf.class, i -> i.type() == null && i.pattern().type() == null).isEmpty()", "false",
                () -> all.find(InstanceOf.class,
                        i -> i.type() == null && i.pattern() != null && i.pattern().type() == null).isEmpty());

        // 4〜7. 抜けがない、つじつま、例外が出ない、読むだけなら変わらない
        completeness(file);
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(java.nio.file.Paths.get("src/main/java"))) {
            for (java.nio.file.Path p : files.filter(f -> f.toString().endsWith(".java"))
                    .collect(java.util.stream.Collectors.toList())) {
                completeness(p);
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- 既存の API との行き来

    private static void bridges() {
        {
            JavaSource s = JavaSource.parse(S("y = obj.bar(new C(2));"));
            MethodCall call = s.find(MethodCall.class).get(0);
            eq("Node.ast: the call node", "true",
                    str(s.findAll(JavaParser.MethodCallContext.class).get(0).ast() == call));
            eq("CallEdit.ast: a method call", "true", str(s.calls().get(0).ast() == call));
            eq("CallEdit.ast: a creation", "ObjectCreation", kind(s.creations().get(0).ast()));
            eq("Node.ast: the innermost one containing it", "true",
                    str(s.findAll(JavaParser.ArgumentsContext.class).get(0).ast() == call));
            eq("Node.ast: the root", "true", str(s.node(s.tree()).ast() == s.ast()));
        }
        {
            JavaSource s = JavaSource.parse("class A { int x; A() { this(1); } void f() { } }");
            eq("MethodEdit.ast: a method", "true", str(s.methods().get(0).ast() == s.find(MethodDecl.class).get(0)));
            eq("MethodEdit.ast: a constructor", "ConstructorDecl", kind(s.constructors().get(0).ast()));
            eq("FieldEdit.ast", "true", str(s.fields().get(0).ast() == s.find(FieldDecl.class).get(0)));
            eq("CallEdit.ast: this(...)", "ConstructorCall", kind(s.calls().get(0).ast()));
        }
        {
            JavaSource all = JavaSource.parse(java.nio.file.Paths.get("src/test/resources/ast/AllSyntax.java"));
            List<String> wrong = new ArrayList<>();
            List<AstNode> nodes = new ArrayList<>();
            nodes.add(all.ast());
            nodes.addAll(all.find(AstNode.class));
            for (AstNode n : nodes) {
                if (n.node().ast() != n) {
                    wrong.add(kind(n) + " at line " + n.line());
                }
            }
            eq("Node.ast: every node of AllSyntax.java comes back", "", str(wrong));

            // 既存の API の編集対象から構文のクラスへ行き、edit() で同じものに戻る
            List<String> notBack = new ArrayList<>();
            List<CallEdit> calls = new ArrayList<>(all.calls());
            calls.addAll(all.creations());
            for (CallEdit c : calls) {
                Expression e = c.ast();
                CallEdit back = e instanceof MethodCall ? ((MethodCall) e).edit()
                        : e instanceof ConstructorCall ? ((ConstructorCall) e).edit()
                        : e instanceof ObjectCreation ? ((ObjectCreation) e).edit() : null;
                if (back != c) {
                    notBack.add(kind(e) + " at line " + c.line());
                }
            }
            List<MethodEdit> methods = new ArrayList<>(all.methods());
            methods.addAll(all.constructors());
            for (MethodEdit m : methods) {
                Decl d = m.ast();
                MethodEdit back = d instanceof MethodDecl ? ((MethodDecl) d).edit()
                        : d instanceof ConstructorDecl ? ((ConstructorDecl) d).edit() : null;
                if (back != m) {
                    notBack.add(kind(d) + " at line " + m.line());
                }
            }
            for (FieldEdit f : all.fields()) {
                if (f.ast().edit() != f) {
                    notBack.add("FieldDecl at line " + f.line());
                }
            }
            eq("ast: every edit of AllSyntax.java comes back through edit()", "", str(notBack));
            eq("ast: AllSyntax.java has calls, creations, methods, constructors and fields", "true",
                    str(!all.calls().isEmpty() && !all.creations().isEmpty() && !all.methods().isEmpty()
                            && !all.constructors().isEmpty() && !all.fields().isEmpty()));
        }

        edit("scenario: drop the calls that are statements, unwrap the others",
                S("wrap(a);\n        y = obj.wrap(b + c) * 2;\n        z = a.a.wrap(d);"),
                S("y = (b + c) * 2;\n        z = d;"),
                s -> {
                    for (MethodCall c : s.find(MethodCall.class, x -> x.name().equals("wrap"))) {
                        if (c.statement() != null) {
                            c.statement().remove();
                        } else {
                            c.replaceWith(c.arguments().get(0));
                        }
                    }
                });
    }

    /** 構文木のノードのクラスを集める。 */
    private static void collectContextClasses(org.antlr.v4.runtime.tree.ParseTree tree, java.util.Set<Class<?>> seen) {
        seen.add(tree.getClass());
        for (int i = 0; i < tree.getChildCount(); i++) {
            collectContextClasses(tree.getChild(i), seen);
        }
    }

    /**
     * 1 ファイルについて、抜けがない（4）、つじつま（5）、例外が出ない（6）、読むだけなら変わらない（7）を確かめる。
     * 見つけた問題を並べて、ファイルごとに 1 件と数える。
     */
    private static void completeness(java.nio.file.Path file) {
        List<String> problems = new ArrayList<>();
        String text;
        JavaSource s;
        try {
            text = Compat.readString(file, java.nio.charset.StandardCharsets.UTF_8);
            s = JavaSource.parse(text);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        try {
            checkCovered(s, s.tree(), problems);
            List<AstNode> nodes = new ArrayList<>();
            nodes.add(s.ast());
            nodes.addAll(s.find(AstNode.class));
            for (AstNode n : nodes) {
                checkConsistent(n, problems);
                callAccessors(n, problems);
            }
            if (!s.text().equals(text)) {
                problems.add("text changed");
            }
        } catch (RuntimeException e) {
            problems.add("EXCEPTION: " + e);
        }
        List<String> shown = problems.size() > 5 ? problems.subList(0, 5) : problems;
        eq("completeness: " + file, "", String.join("\n", shown) + (problems.size() > 5 ? "\n..." : ""));
    }

    /** 4. 構文木のノードが、文法との対応のとおりのクラスになっているか。 */
    private static void checkCovered(JavaSource s, org.antlr.v4.runtime.tree.ParseTree tree, List<String> problems) {
        if (!(tree instanceof org.antlr.v4.runtime.ParserRuleContext)) {
            return;
        }
        org.antlr.v4.runtime.ParserRuleContext ctx = (org.antlr.v4.runtime.ParserRuleContext) tree;
        Class<? extends AstNode> expected = expectedClass(ctx);
        if (expected != null) {
            AstNode found = s.astTree().enclosing(ctx);
            AstNode n = found != null && found.node().context() == ctx ? found : null; // ちょうど ctx を指すものだけ
            if (!expected.isInstance(n)) {
                problems.add("gap: " + ctx.getClass().getSimpleName() + " at line " + ctx.getStart().getLine()
                        + " is " + kind(n) + ", not " + expected.getSimpleName());
            }
        }
        for (int i = 0; i < ctx.getChildCount(); i++) {
            checkCovered(s, ctx.getChild(i), problems);
        }
    }

    /** このノードがなるべきクラス。決まりがなければ null。 */
    private static Class<? extends AstNode> expectedClass(org.antlr.v4.runtime.ParserRuleContext ctx) {
        if (ctx instanceof JavaParser.ExpressionContext) {
            return Expression.class;
        }
        if (ctx instanceof JavaParser.StatementContext) {
            return Statement.class;
        }
        if (ctx instanceof JavaParser.BlockStatementContext) {
            JavaParser.BlockStatementContext b = (JavaParser.BlockStatementContext) ctx;
            return b.localVariableDeclaration() != null ? LocalVariable.class
                    : b.localTypeDeclaration() != null ? LocalTypeStatement.class : null;
        }
        if (ctx instanceof JavaParser.TypeDeclarationContext || ctx instanceof JavaParser.LocalTypeDeclarationContext) {
            return TypeDecl.class;
        }
        if (ctx instanceof JavaParser.CompactConstructorDeclarationContext) {
            return ConstructorDecl.class;
        }
        if (ctx instanceof JavaParser.EnumConstantContext) {
            return EnumConstant.class;
        }
        if (ctx instanceof JavaParser.ClassBodyDeclarationContext || ctx instanceof JavaParser.InterfaceBodyDeclarationContext
                || ctx instanceof JavaParser.AnnotationTypeElementDeclarationContext) {
            boolean semicolonOnly = ctx.getChildCount() == 1 && ctx.getChild(0) instanceof org.antlr.v4.runtime.tree.TerminalNode;
            return semicolonOnly ? null : Decl.class;
        }
        return null;
    }

    /** 5. 子の parent() が自分で、子の範囲が自分の範囲の中にあり、隣り合う子が順番どおりで重ならないか。 */
    private static void checkConsistent(AstNode n, List<String> problems) {
        int previousStop = -1;
        for (AstNode c : n.children()) {
            if (c.parent() != n) {
                problems.add("parent: " + kind(c) + " at line " + c.line() + " under " + kind(n));
            }
            int start = c.node().context().getStart().getTokenIndex();
            int stop = c.node().context().getStop().getTokenIndex();
            if (start < n.node().context().getStart().getTokenIndex() || stop > n.node().context().getStop().getTokenIndex()) {
                problems.add("range: " + kind(c) + " at line " + c.line() + " is outside " + kind(n));
            }
            if (start <= previousStop) {
                problems.add("order: " + kind(c) + " at line " + c.line() + " overlaps the previous child of " + kind(n));
            }
            previousStop = stop;
        }
    }

    /** 6. 引数なしで戻り値のある public メソッドを、すべて呼ぶ。 */
    private static void callAccessors(AstNode n, List<String> problems) {
        for (java.lang.reflect.Method m : n.getClass().getMethods()) {
            if (m.getParameterCount() != 0 || m.getReturnType() == void.class || m.getDeclaringClass() == Object.class) {
                continue;
            }
            try {
                m.invoke(n);
            } catch (java.lang.reflect.InvocationTargetException e) {
                problems.add("exception: " + kind(n) + "." + m.getName() + "() at line " + n.line() + ": " + e.getCause());
            } catch (IllegalAccessException e) {
                problems.add("access: " + kind(n) + "." + m.getName() + "(): " + e);
            }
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
