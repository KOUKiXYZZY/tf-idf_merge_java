package jmerge;

import jedit.Compat;
import java.util.List;
import java.util.stream.Collectors;

import jedit.JavaSource;
import jmerge.diff.MemberDiff;
import jmerge.diff.MemberPair;
import jmerge.diff.Status;
import jmerge.review.Choice;
import jmerge.review.FolderReview;
import jmerge.review.HunkChoice;
import jmerge.review.MergeReview;
import jmerge.review.Similarity;

/** 依存なしのテスト。期待する文字列との完全一致で確かめる。失敗があれば終了コード 1。 */
public final class MergeTests {
    private static int passed;
    private static int failed;

    static final String LEFT = "package p;\n"
            + "\n"
            + "class Foo {\n"
            + "    int total;\n"
            + "    int onlyLeft = 1;\n"
            + "\n"
            + "    /** left doc */\n"
            + "    int calc(int a) {\n"
            + "        validate(a);\n"
            + "        int r = a * 2;\n"
            + "        return r;\n"
            + "    }\n"
            + "\n"
            + "    void same() {\n"
            + "        run();\n"
            + "    }\n"
            + "\n"
            + "    void commentOnly() {\n"
            + "        // left comment\n"
            + "        run();\n"
            + "    }\n"
            + "\n"
            + "    void leftOnly() {\n"
            + "        left();\n"
            + "    }\n"
            + "\n"
            + "    void plain(int x) {\n"
            + "        left(x);\n"
            + "    }\n"
            + "}\n";
    static final String RIGHT = "package p;\n"
            + "\n"
            + "class Foo {\n"
            + "    int total;\n"
            + "\n"
            + "    void plain(int x) {\n"
            + "        right(x);\n"
            + "    }\n"
            + "\n"
            + "    void commentOnly() {\n"
            + "        // right comment\n"
            + "        run();\n"
            + "    }\n"
            + "\n"
            + "    /** right doc */\n"
            + "    int calc(int a) {\n"
            + "        check(a);\n"
            + "        // ADD開始 <K-12>\n"
            + "        audit(a);\n"
            + "        // ADD終了 <K-12>\n"
            + "        int r = a * 2;\n"
            + "        return r;\n"
            + "    }\n"
            + "\n"
            + "    void same() {\n"
            + "        run();\n"
            + "    }\n"
            + "\n"
            + "    // ADD開始 <K-07>\n"
            + "    void rightOnly() {\n"
            + "        right();\n"
            + "    }\n"
            + "    // ADD終了 <K-07>\n"
            + "\n"
            + "    void rightOnly2() {\n"
            + "    }\n"
            + "}\n";
    static final String MERGED = "package p;\n"
            + "\n"
            + "class Foo {\n"
            + "    int total;\n"
            + "    int onlyLeft = 1;\n"
            + "\n"
            + "    void plain(int x) {\n"
            + "        left(x);\n"
            + "    }\n"
            + "\n"
            + "    void commentOnly() {\n"
            + "        // left comment\n"
            + "        run();\n"
            + "    }\n"
            + "\n"
            + "    /** left doc */\n"
            + "    int calc(int a) {\n"
            + "        validate(a);\n"
            + "        int r = a * 2;\n"
            + "        return r;\n"
            + "    }\n"
            + "\n"
            + "    void same() {\n"
            + "        run();\n"
            + "    }\n"
            + "\n"
            + "    // ADD開始 <K-07>\n"
            + "    void rightOnly() {\n"
            + "        right();\n"
            + "    }\n"
            + "    // ADD終了 <K-07>\n"
            + "\n"
            + "    void leftOnly() {\n"
            + "        left();\n"
            + "    }\n"
            + "}\n";

    public static void main(String[] args) {
        pairing();
        diffs();
        regions();
        markersInStrings();
        merging();
        regionsWhenTaking();
        comments();
        rightComments();
        review();
        folder();

        System.out.println(passed + " passed, " + failed + " failed");
        System.out.println(failed == 0 ? "ALL PASSED" : "FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static MemberDiff diff(String left, String right) {
        return MemberDiff.of(JavaSource.parse(left), JavaSource.parse(right));
    }

    private static MemberPair pair(MemberDiff d, String key) {
        return d.pairs().stream().filter(p -> p.key().equals(key)).findFirst().get();
    }

    private static String cls(String body) {
        return "class A {\n" + Compat.indent(body, 4) + "}\n";
    }

    // ---------------------------------------------------------------- 組にする

    private static void pairing() {
        MemberDiff d = diff(LEFT, RIGHT);
        eq("pairs in right order, left-only after its left neighbour",
                "Foo#total SAME, Foo#onlyLeft LEFT_ONLY, Foo#plain(int) CHANGED, Foo#commentOnly() SAME, "
                        + "Foo#leftOnly() LEFT_ONLY, Foo#calc(int) CHANGED, Foo#same() SAME, Foo#rightOnly() RIGHT_ONLY, "
                        + "Foo#rightOnly2() RIGHT_ONLY",
                d.pairs().stream().map(p -> p.key() + " " + p.status()).collect(Collectors.joining(", ")));
        MemberPair calc = pair(d, "Foo#calc(int)");
        eq("pair details", "METHOD Foo calc 7 15", calc.kind() + " " + calc.className() + " " + calc.name() + " "
                + calc.leftLine() + " " + calc.rightLine());
        eq("left text starts at the Javadoc", "/** left doc */\nint calc(int a) {\n    validate(a);\n    int r = a * 2;\n    return r;\n}",
                calc.leftText());
        eq("comment-only difference is SAME but not sameText", "false", String.valueOf(pair(d, "Foo#commentOnly()").sameText()));
        eq("identical is sameText", "true", String.valueOf(pair(d, "Foo#same()").sameText()));
        eq("only sides", "true", String.valueOf(pair(d, "Foo#leftOnly()").right() == null && pair(d, "Foo#rightOnly()").left() == null));

        MemberDiff o = diff("class A {\n    A() {}\n    A(int x) {}\n    void f(int a) {}\n    void f(String a) {}\n    int a, b;\n"
                        + "    class In {\n        void f(int a) {}\n    }\n}\n",
                "class A {\n    class In {\n        void f(int a) { x(); }\n    }\n    int b;\n    void f(String a) {}\n    A(int y) {}\n}\n");
        eq("overloads, constructors, nested classes, fields with several names",
                "A#<init>() LEFT_ONLY, A.In#f(int) CHANGED, A#b CHANGED, A#f(String) SAME, A#<init>(int) CHANGED, A#f(int) LEFT_ONLY",
                o.pairs().stream().map(p -> p.key() + " " + p.status()).collect(Collectors.joining(", ")));
        eq("kinds", "CONSTRUCTOR METHOD FIELD", o.pairs().get(0).kind() + " " + o.pairs().get(1).kind() + " " + o.pairs().get(2).kind());

        MemberDiff ws = diff("class A {\n\tvoid f() {\n\t\tif (a) {\n\t\t\tg();\n\t\t}\n\t}\n}\n",
                "class A {\n    void f()\n    {\n        if (a) { g(); }\n    }\n}\n");
        eq("layout differences only: SAME", "SAME", ws.pairs().get(0).status().toString());
        MemberDiff block = diff("class A {\n\tString s = \"\"\"\n\t\t\tline1\n\t\t\t  line2\n\t\t\t\"\"\";\n}\n",
                "class A {\n    String s = \"\"\"\n            line1\n              line2\n            \"\"\";\n}\n");
        eq("text blocks: the indentation around the content does not count", "SAME", block.pairs().get(0).status().toString());
        MemberDiff block2 = diff("class A {\n    String s = \"\"\"\n        line1\n          line2\n        \"\"\";\n}\n",
                "class A {\n    String s = \"\"\"\n        line1\n            line2\n        \"\"\";\n}\n");
        eq("text blocks: indentation inside the content counts", "CHANGED", block2.pairs().get(0).status().toString());
        MemberDiff anon = diff("class A {\n    Object o = new Object() {\n        void h() {}\n    };\n}\n", "class A {\n}\n");
        eq("members of anonymous classes are not paired", "A#o LEFT_ONLY",
                anon.pairs().stream().map(p -> p.key() + " " + p.status()).collect(Collectors.joining(", ")));
    }

    // ---------------------------------------------------------------- 差分

    private static void diffs() {
        MemberDiff d = diff(LEFT, RIGHT);
        eq("unified diff", "--- left:27\n+++ right:6\n@@ -1,3 +1,3 @@\n void plain(int x) {\n-    left(x);\n+    right(x);\n }\n",
                pair(d, "Foo#plain(int)").unifiedDiff());
        eq("no diff for SAME and for one-sided pairs", "", pair(d, "Foo#same()").unifiedDiff() + pair(d, "Foo#leftOnly()").unifiedDiff());
        eq("deltas", "2", String.valueOf(pair(d, "Foo#calc(int)").deltas().size()));
        MemberDiff named = MemberDiff.of(JavaSource.parse(LEFT), JavaSource.parse(RIGHT),
                Options.defaults().names("old/Foo.java", "new/Foo.java").context(0));
        eq("names and context", "--- old/Foo.java:27\n+++ new/Foo.java:6\n@@ -2,1 +2,1 @@\n-    left(x);\n+    right(x);\n",
                pair(named, "Foo#plain(int)").unifiedDiff());
        MemberDiff tabs = diff("class A {\n\tvoid f() {\n\t\tg();\n\t\told();\n\t}\n}\n", "class A {\n    void f() {\n        g();\n        fresh();\n    }\n}\n");
        eq("indent units are aligned before comparing", "--- left:2\n+++ right:2\n@@ -1,4 +1,4 @@\n void f() {\n     g();\n-    old();\n+    fresh();\n }\n",
                tabs.pairs().get(0).unifiedDiff());
    }

    // ---------------------------------------------------------------- 禁止領域の読み取り

    private static void regions() {
        MemberDiff d = diff(LEFT, RIGHT);
        eq("regions of the right source", "ADD <K-12> 18-20, ADD <K-07> 29-33",
                d.regions().stream().map(r -> r.kind() + " <" + r.id() + "> " + r.startLine() + "-" + r.endLine()).collect(Collectors.joining(", ")));
        eq("region lines", "[    // ADD開始 <K-12>,         audit(a);,     // ADD終了 <K-12>]".replace("[    ", "[        ").replace(",     //", ",         //"),
                d.regions().get(0).lines().toString());
        eq("regions of a pair", "K-12", pair(d, "Foo#calc(int)").regions().get(0).id());
        eq("region around a member belongs to it", "K-07", pair(d, "Foo#rightOnly()").regions().get(0).id());
        eq("no regions", "0", String.valueOf(pair(d, "Foo#plain(int)").regions().size() + d.leftRegions().size()));

        MemberDiff m = diff("class A {\n}\n", cls("//ADD開始<1>\n"
                + "int a;\n"
                + "//  MOD開始   <A-b_1.2>\n"
                + "int b;\n"
                + "// DEL開始 <z>\n"
                + "// MOD終了 <A-b_1.2>\n"
                + "//ADD終了  <1>\n"
                + "// DEL終了 <other>\n"
                + "// ADD開始 <1>\n"
                + "int c;\n"
                + "// ADD終了 <1>\n"
                + "int notMarker; // ADD開始 1\n"));
        eq("spacing, ids, nesting, same id twice",
                "ADD <1> 2-8, MOD <A-b_1.2> 4-7, ADD <1> 10-12",
                m.regions().stream().map(r -> r.kind() + " <" + r.id() + "> " + r.startLine() + "-" + r.endLine()).collect(Collectors.joining(", ")));
        eq("markers without a partner", "DEL開始 <z> 6, DEL終了 <other> 9",
                m.unmatchedMarkers().stream().map(x -> x.kind() + (x.start() ? "開始" : "終了") + " <" + x.id() + "> " + x.line()).collect(Collectors.joining(", ")));
    }

    private static void markersInStrings() {
        MemberDiff str = diff("class A {\n}\n", "class A {\n    String s = \"// ADD開始 <1>\";\n    String t = \"// ADD終了 <1>\";\n"
                + "    /* // MOD開始 <2> */\n    int x;\n    /* // MOD終了 <2> */\n    int y; // DEL開始 <3>\n    int z; // DEL終了 <3>\n}\n");
        eq("only line comments are markers", "DEL <3> 7-8 0",
                str.regions().stream().map(r -> r.kind() + " <" + r.id() + "> " + r.startLine() + "-" + r.endLine()).collect(Collectors.joining(", "))
                        + " " + str.unmatchedMarkers().size());
        pair(str, "A#s").drop();
        eq("a member with marker text in a string can be dropped", "false", String.valueOf(str.result().contains("String s")));
    }

    // ---------------------------------------------------------------- マージ

    private static void merging() {
        MemberDiff none = diff(LEFT, RIGHT);
        eq("no operations: the right text", RIGHT, none.result());

        MemberDiff d = diff(LEFT, RIGHT);
        eq("preview is the left text", "/** left doc */\nint calc(int a) {\n    validate(a);\n    int r = a * 2;\n    return r;\n}",
                pair(d, "Foo#calc(int)").preview());
        eq("preview does not decide", RIGHT, d.result());
        pair(d, "Foo#plain(int)").takeLeft();
        pair(d, "Foo#onlyLeft").takeLeft();
        pair(d, "Foo#commentOnly()").takeLeft();
        pair(d, "Foo#calc(int)").takeLeft();
        pair(d, "Foo#leftOnly()").takeLeft();
        pair(d, "Foo#rightOnly2()").drop();
        eq("merged result", MERGED, d.result());
        eq("result twice", MERGED, d.result());
        eq("merged result is Java", "8", String.valueOf(JavaSource.parse(d.result()).methods().size() + JavaSource.parse(d.result()).fields().size()));
        eq("report: what was done, and the right region that was not taken", "true", String.valueOf(
                d.report().contains("Foo#calc(int)") && d.report().contains("takeLeft") && d.report().contains("drop")
                        && d.report().contains("right の ADD <K-12> は採用しなかった: audit(a);")));
        eq("the note is kept on the pair", "[right の ADD <K-12> は採用しなかった: audit(a);]", pair(d, "Foo#calc(int)").notes().toString());
        eq("no note without a region", "[]", pair(d, "Foo#plain(int)").notes().toString());

        MemberDiff after = diff("class A {\n    void n() {}\n}\n", "class A {\n    // ADD開始 <1>\n    void m() {}\n    // ADD終了 <1>\n}\n");
        pair(after, "A#n()").takeLeft();
        eq("added member goes after the region", "class A {\n    // ADD開始 <1>\n    void m() {}\n    // ADD終了 <1>\n\n    void n() {}\n}\n", after.result());

        MemberDiff tabs = diff("class A {\n\tvoid f() {\n\t\tif (a) {\n\t\t\told();\n\t\t}\n\t}\n}\n", "class A {\n    void f() {\n        fresh();\n    }\n}\n");
        tabs.pairs().get(0).takeLeft();
        eq("left text is fitted to the right indent", "class A {\n    void f() {\n        if (a) {\n            old();\n        }\n    }\n}\n", tabs.result());

        MemberDiff crlf = diff("class A {\n    void f() {\n        old();\n    }\n}\n", "class A {\r\n    void f() {\r\n        fresh();\r\n    }\r\n}\r\n");
        crlf.pairs().get(0).takeLeft();
        eq("line ends of the right source", "class A {\r\n    void f() {\r\n        old();\r\n    }\r\n}\r\n", crlf.result());

        MemberDiff tail = diff("class A {\n    int a = 1; // left\n}\n", "class A {\n    // far\n\n    int a = 2; // right\n}\n");
        tail.pairs().get(0).takeLeft();
        eq("comments outside the member stay", "class A {\n    // far\n\n    int a = 1; // right\n}\n", tail.result());

        MemberDiff gone = diff("class A {\n}\n", "class A {\n    // far\n\n    /** doc */\n    void f() {}\n\n    void g() {}\n}\n");
        gone.pairs().get(0).drop();
        eq("drop removes exactly the member", "class A {\n    // far\n\n    void g() {}\n}\n", gone.result());

        MemberDiff over = diff("class A {\n    void f() { left(); }\n}\n", "class A {\n    void f() { right(); }\n}\n");
        over.pairs().get(0).takeLeft();
        over.pairs().get(0).keepRight();
        eq("keepRight cancels", "class A {\n    void f() { right(); }\n}\n", over.result());

        throwsEx("takeLeft on a right-only pair", IllegalStateException.class, () -> pair(diff(LEFT, RIGHT), "Foo#rightOnly2()").takeLeft());
        throwsEx("drop on a left-only pair", IllegalStateException.class, () -> pair(diff(LEFT, RIGHT), "Foo#leftOnly()").drop());
        throwsEx("left-only member of a class the right does not have", IllegalArgumentException.class,
                () -> diff("class A {\n    class In {\n        void f() {}\n    }\n}\n", "class A {\n}\n").pairs().get(0).takeLeft());
    }

    // ---------------------------------------------------------------- 禁止領域: left のものは必ず残る。right のものは持ち込まない

    /** left を採用した結果と、その説明。 */
    private static String taken(String left, String right) {
        MemberDiff d = diff(cls(left), cls(right));
        d.pairs().get(0).takeLeft();
        return d.result();
    }

    private static String notesOf(String left, String right) {
        MemberDiff d = diff(cls(left), cls(right));
        d.pairs().get(0).takeLeft();
        return String.join(" | ", d.pairs().get(0).notes());
    }

    private static void regionsWhenTaking() {
        String rightX = "// ADD開始 <X>\nx();\n// ADD終了 <X>\n";
        String right = "int f() {\n    a1();\n" + Compat.indent(rightX, 4) + "    b1();\n    return 0;\n}\n";
        String left = "int f() {\n    a2();\n    b2();\n    return 0;\n}\n";
        eq("a right region inside the member is not brought over", cls(left), taken(left, right));
        eq("it is named in the notes", "right の ADD <X> は採用しなかった: x();", notesOf(left, right));
        eq("MOD and DEL are the same", cls(left) + cls(left), taken(left, right.replace("ADD", "MOD")) + taken(left, right.replace("ADD", "DEL")));
        String nested = "int f() {\n    a1();\n    // ADD開始 <X>\n    // MOD開始 <Y>\n    y();\n    // MOD終了 <Y>\n    // ADD終了 <X>\n    b1();\n}\n";
        eq("nested right regions", cls(left), taken(left, nested));
        eq("nested: the outer one is named, with what was inside", "right の ADD <X> は採用しなかった: // MOD開始 <Y> / y(); / // MOD終了 <Y>",
                notesOf(left, nested));
        eq("two right regions", "right の ADD <1> は採用しなかった: first(); | right の DEL <2> は採用しなかった: // last();",
                notesOf("void f() {\n    mid2();\n}\n",
                        "void f() {\n    // ADD開始 <1>\n    first();\n    // ADD終了 <1>\n    mid();\n    // DEL開始 <2>\n    // last();\n    // DEL終了 <2>\n}\n"));

        String leftL = "// ADD開始 <L>\nl();\n// ADD終了 <L>\n";
        String withL = "int f() {\n    a2();\n" + Compat.indent(leftL, 4) + "    return 0;\n}\n";
        eq("a left region always comes along", cls(withL), taken(withL, "int f() {\n    return 1;\n}\n"));
        eq("left region and right region: only the left one is in the result", cls(withL), taken(withL, right));
        String leftX = "int f() {\n    a1();\n    // ADD開始 <X>\n    leftVersion();\n    // ADD終了 <X>\n    b1();\n    return 0;\n}\n";
        eq("the same region on both sides: the left one", cls(leftX), taken(leftX, right));
        MemberDiff d = diff(cls(withL), cls(right));
        eq("regions can be read from both sides", "L X", d.pairs().get(0).leftRegions().get(0).id() + " " + d.pairs().get(0).regions().get(0).id());
        eq("preview is the left text, with its region", "true", String.valueOf(d.pairs().get(0).preview().contains("l();")
                && !d.pairs().get(0).preview().contains("x();")));

        String wholeRight = "// MOD開始 <9>\nvoid f() {\n    right();\n}\n// MOD終了 <9>\n";
        eq("a right region around the member: the member is replaced, the markers outside it stay",
                cls("// MOD開始 <9>\nvoid f() {\n    left();\n}\n// MOD終了 <9>\n"), taken("void f() {\n    left();\n}\n", wholeRight));
        eq("nothing was lost, so no note", "", notesOf("void f() {\n    left();\n}\n", wholeRight));
        String wrappedLeft = "// ADD開始 <L>\nvoid f() {\n    left();\n}\n// ADD終了 <L>\n";
        String plainRight = "void f() {\n    right();\n}\n";
        eq("left markers around the member come along", cls(wrappedLeft), taken(wrappedLeft, plainRight));
        eq("and that is named", "left の ADD <L> のマーカーも結果に入れた", notesOf(wrappedLeft, plainRight));
        eq("inside the right markers that are around the member", cls("// MOD開始 <9>\n" + wrappedLeft + "// MOD終了 <9>\n"),
                taken(wrappedLeft, wholeRight));
        eq("the same region is already around the right member: not twice", cls(wrappedLeft),
                taken(wrappedLeft, "// ADD開始 <L>\n" + plainRight + "// ADD終了 <L>\n"));
        eq("nested left regions around the member",
                cls("// ADD開始 <O>\n// MOD開始 <I>\nvoid f() {\n    left();\n}\n// MOD終了 <I>\n// ADD終了 <O>\n"),
                taken("// ADD開始 <O>\n// MOD開始 <I>\nvoid f() {\n    left();\n}\n// MOD終了 <I>\n// ADD終了 <O>\n", plainRight));
        eq("above the comment that belongs to the member", cls("// ADD開始 <L>\n/** doc */\nvoid f() {\n    left();\n}\n// ADD終了 <L>\n"),
                taken("// ADD開始 <L>\n/** doc */\nvoid f() {\n    left();\n}\n// ADD終了 <L>\n", plainRight));
        eq("a left region around several members: the taken member gets its own markers",
                cls("// ADD開始 <L>\nvoid f() {\n    left();\n}\n// ADD終了 <L>\n\nvoid g() {}\n"),
                taken("// ADD開始 <L>\nvoid f() {\n    left();\n}\n\nvoid g() {}\n// ADD終了 <L>\n", plainRight + "\nvoid g() {}\n"));
        eq("a field", cls("// MOD開始 <L>\nint a = 1;\n// MOD終了 <L>\n"), taken("// MOD開始 <L>\nint a = 1;\n// MOD終了 <L>\n", "int a = 2;\n"));
        eq("markers written in another way are written in the usual way", cls(wrappedLeft),
                taken("//ADD開始<L>\nvoid f() {\n    left();\n}\n//  ADD終了  <L>\n", plainRight));
        MemberDiff wc = diff(cls(wrappedLeft), cls(plainRight));
        wc.pairs().get(0).takeLeftBeforeComment("採用");
        eq("with a comment: the comment is inside the markers", cls("// ADD開始 <L>\n// 採用\nvoid f() {\n    left();\n}\n// ADD終了 <L>\n"), wc.result());
        eq("result twice", wc.result(), wc.result());
        MemberDiff addW = diff("class A {\n    void m() {}\n\n    // ADD開始 <L>\n    /** doc */\n    void n() {}\n    // ADD終了 <L>\n}\n", "class A {\n    void m() {}\n}\n");
        pair(addW, "A#n()").takeLeft();
        eq("a member that is added, with its markers", "class A {\n    void m() {}\n\n    // ADD開始 <L>\n    /** doc */\n    void n() {}\n    // ADD終了 <L>\n}\n", addW.result());
        pair(addW, "A#n()").comment("追加");
        eq("added, with markers and a comment", "class A {\n    void m() {}\n\n    // ADD開始 <L>\n    // 追加\n    /** doc */\n    void n() {}\n    // ADD終了 <L>\n}\n", addW.result());
        MemberDiff addCrlf = diff("class A {\n    // ADD開始 <L>\n    int n;\n    // ADD終了 <L>\n}\n", "class A {\r\n    int m;\r\n}\r\n");
        addCrlf.pairs().stream().filter(x -> x.status() == Status.LEFT_ONLY).findFirst().get().takeLeft();
        eq("added field, line ends of the right source", "class A {\r\n    int m;\r\n    // ADD開始 <L>\r\n    int n;\r\n    // ADD終了 <L>\r\n}\r\n", addCrlf.result());
        eq("a left region that leaves the member: only the marker inside comes along, and that is named",
                "left の ADD <L> のマーカーの片方がメンバーの外にあるので、結果に入っていない",
                notesOf("void f() {\n    // ADD開始 <L>\n    left();\n}\nvoid g() {\n    // ADD終了 <L>\n}\n", plainRight + "void g() {\n}\n"));
        String straddle = "void f() {\n    // ADD開始 <9>\n    right();\n}\nvoid g() {\n    // ADD終了 <9>\n}\n";
        eq("a right region that leaves the member: the member is replaced all the same",
                cls("void f() {\n    left();\n}\nvoid g() {\n    // ADD終了 <9>\n}\n"), taken("void f() {\n    left();\n}\n", straddle));
        eq("the marker that loses its partner is named", "right の ADD <9> のマーカーの片方がなくなった", notesOf("void f() {\n    left();\n}\n", straddle));

        MemberDiff into = diff("class A {\n    class In {\n        void f() {\n            // ADD開始 <L>\n            l();\n            // ADD終了 <L>\n        }\n    }\n}\n",
                "// ADD開始 <c>\nclass A {\n    class In {\n    }\n}\n// ADD終了 <c>\n");
        into.pairs().get(0).takeLeft();
        eq("adding into a class inside a right region", "true", String.valueOf(into.result().contains("// ADD開始 <L>")
                && into.result().startsWith("// ADD開始 <c>\n") && into.result().contains("void f() {")));

        MemberDiff dropped = diff("class A {\n}\n", cls("void f() {\n    // ADD開始 <X>\n    x();\n    // ADD終了 <X>\n}\n\nvoid g() {}\n"));
        dropped.pairs().get(0).drop();
        eq("drop: a member with a right region is removed too", "true", String.valueOf(!dropped.result().contains("f()")
                && !dropped.result().contains("ADD") && dropped.result().contains("void g() {}")));
        eq("drop: the region is named", "[right の ADD <X> ごと削除した: x();]", dropped.pairs().get(0).notes().toString());
        MemberDiff wrapped = diff("class A {\n}\n", cls(wholeRight + "\nvoid g() {}\n"));
        wrapped.pairs().get(0).drop();
        eq("drop: a member inside a right region, the markers stay", cls("// MOD開始 <9>\n// MOD終了 <9>\n\nvoid g() {}\n"), wrapped.result());
    }

    // ---------------------------------------------------------------- left を採用したメンバーに付けるコメント

    private static String commented(String left, String right, String comment) {
        MemberDiff d = diff(cls(left), cls(right));
        MemberPair p = d.pairs().get(0);
        p.takeLeft();
        p.comment(comment);
        return d.result();
    }

    private static void comments() {
        String left = "int f() {\n    return 1;\n}\n";
        String right = "int f() {\n    return 2;\n}\n";
        eq("a comment above the taken member", cls("// old から採用\n" + left), commented(left, right, "old から採用"));
        eq("result twice", "true", String.valueOf(commented(left, right, "x").equals(commented(left, right, "x"))));
        eq("several lines", cls("// 1 行目\n// 2 行目\n" + left), commented(left, right, "1 行目\n2 行目"));
        eq("a line that is already a comment stays", cls("// TAKEN <K-1>\n" + left), commented(left, right, "// TAKEN <K-1>"));
        eq("a block comment stays", cls("/* from old */\n" + left), commented(left, right, "/* from old */"));
        eq("above the comment that belongs to the member", cls("// 採用\n/** doc */\n" + left),
                commented("/** doc */\n" + left, "/** old doc */\n" + right, "採用"));
        eq("null or empty: no comment", cls(left) + cls(left), commented(left, right, null) + commented(left, right, ""));
        eq("a field", cls("// 採用\nint a = 1;\n"), commented("int a = 1;\n", "int a = 2;\n", "採用"));

        MemberDiff d = diff(cls(left), cls(right));
        MemberPair p = d.pairs().get(0);
        eq("returns the pair, and can be read back", "// 採用", p.comment("採用").comment());
        eq("without takeLeft the comment is not written", cls(right), d.result());
        p.takeLeft();
        eq("order of the calls does not matter", cls("// 採用\n" + left), d.result());
        p.comment(null);
        eq("cleared", cls(left) + "null", d.result() + p.comment());
        p.comment("採用");
        p.keepRight();
        eq("keepRight: not written", cls(right), d.result());

        MemberDiff added = diff("class A {\n    void m() {}\n\n    /** doc */\n    void n() {}\n}\n", "class A {\n    void m() {}\n}\n");
        pair(added, "A#n()").takeLeft();
        pair(added, "A#n()").comment("old から追加");
        eq("a member that is added", "class A {\n    void m() {}\n\n    // old から追加\n    /** doc */\n    void n() {}\n}\n", added.result());

        MemberDiff gone = diff("class A {\n}\n", "class A {\n    void f() {}\n\n    void g() {}\n}\n");
        gone.pairs().get(0).drop();
        gone.pairs().get(0).comment("消した");
        eq("drop: nothing to put the comment on", "true", String.valueOf(!gone.result().contains("消した") && !gone.result().contains("f()")));

        MemberDiff one = diff(cls(left), cls(right));
        one.pairs().get(0).takeLeftBeforeComment("old から採用");
        eq("takeLeftBeforeComment: take and comment in one call", cls("// old から採用\n" + left), one.result());
        eq("it is the same as takeLeft and comment", "// old から採用", one.pairs().get(0).comment());
        MemberDiff badComment = diff(cls(left), cls(right));
        throwsEx("takeLeftBeforeComment checks the comment first", IllegalArgumentException.class, () -> badComment.pairs().get(0).takeLeftBeforeComment("/* open"));
        eq("and then nothing was taken", cls(right), badComment.result());

        String region = "    // ADD開始 <X>\n    x();\n    // ADD終了 <X>\n";
        MemberDiff withRegion = diff(cls("int f() {\n    a();\n    return 1;\n}\n"), cls("int f() {\n    a();\n" + region + "    return 2;\n}\n"));
        withRegion.pairs().get(0).takeLeftBeforeComment("採用");
        eq("a member whose right side has a region", cls("// 採用\nint f() {\n    a();\n    return 1;\n}\n"), withRegion.result());

        MemberDiff crlf = diff("class A {\n    void f() {\n        old();\n    }\n}\n", "class A {\r\n    void f() {\r\n        fresh();\r\n    }\r\n}\r\n");
        crlf.pairs().get(0).takeLeft();
        crlf.pairs().get(0).comment("a\nb");
        eq("line ends of the right source", "class A {\r\n    // a\r\n    // b\r\n    void f() {\r\n        old();\r\n    }\r\n}\r\n", crlf.result());
        MemberDiff tabs = diff("class A {\n\tvoid f() {\n\t\told();\n\t}\n}\n", "class A {\n\tvoid f() {\n\t\tfresh();\n\t}\n}\n");
        tabs.pairs().get(0).takeLeft();
        tabs.pairs().get(0).comment("採用");
        eq("indent of the right source", "class A {\n\t// 採用\n\tvoid f() {\n\t\told();\n\t}\n}\n", tabs.result());
        eq("the report shows the comment", "true", String.valueOf(tabs.report().contains("コメント: // 採用")));
        throwsEx("a comment that would break the source", IllegalArgumentException.class, () -> diff(cls(left), cls(right)).pairs().get(0).comment("/* a */ int x;"));
        eq("the end of a block comment inside a line comment is harmless", cls("// a */ b\n" + left), commented(left, right, "a */ b"));
        throwsEx("an unclosed block comment", IllegalArgumentException.class, () -> diff(cls(left), cls(right)).pairs().get(0).comment("/* open"));
    }

    // ---------------------------------------------------------------- right を残したメンバーに付けるコメント

    private static void rightComments() {
        String left = "int f() {\n    return 1;\n}\n";
        String right = "int f() {\n    return 2;\n}\n";
        MemberDiff d = diff(cls(left), cls(right));
        MemberPair p = d.pairs().get(0);
        p.takeRightBeforeComment("new のまま");
        eq("takeRightBeforeComment: right stays, with a comment above", cls("// new のまま\n" + right), d.result());
        eq("it can be read back", "// new のまま", p.comment());
        eq("the report shows it", "true", String.valueOf(d.report().contains("takeRight") && d.report().contains("コメント: // new のまま")));
        p.takeLeftBeforeComment("old から採用");
        eq("takeLeftBeforeComment after it wins", cls("// old から採用\n" + left), d.result());
        p.takeRightBeforeComment("やっぱり new");
        eq("and back again", cls("// やっぱり new\n" + right), d.result());
        p.keepRight();
        eq("keepRight: not written", cls(right), d.result());

        MemberDiff doc = diff(cls("/** old doc */\n" + left), cls("/** doc */\n" + right));
        doc.pairs().get(0).takeRightBeforeComment("1 行目\n2 行目");
        eq("above the comment that belongs to the member", cls("// 1 行目\n// 2 行目\n/** doc */\n" + right), doc.result());
        MemberDiff block = diff(cls(left), cls(right));
        block.pairs().get(0).takeRightBeforeComment("/* new のまま */");
        eq("a block comment stays", cls("/* new のまま */\n" + right), block.result());
        MemberDiff none = diff(cls(left), cls(right));
        none.pairs().get(0).takeRightBeforeComment(null);
        eq("null: right stays and nothing is written", cls(right), none.result());

        MemberDiff same = diff(cls(right), cls(right));
        same.pairs().get(0).takeRightBeforeComment("確認済み");
        eq("a member that is the same on both sides", cls("// 確認済み\n" + right), same.result());
        MemberDiff only = diff("class A {\n}\n", "class A {\n    void f() {}\n\n    int a = 1;\n}\n");
        pair(only, "A#f()").takeRightBeforeComment("new だけ");
        pair(only, "A#a").takeRightBeforeComment("フィールド");
        eq("right-only members, a method and a field", "class A {\n    // new だけ\n    void f() {}\n\n    // フィールド\n    int a = 1;\n}\n", only.result());
        MemberDiff leftOnly = diff("class A {\n    void m() {}\n\n    void n() {}\n}\n", "class A {\n    void m() {}\n}\n");
        throwsEx("left-only: there is nothing on the right", IllegalStateException.class, () -> pair(leftOnly, "A#n()").takeRightBeforeComment("x"));

        String body = "int f() {\n    a();\n    // ADD開始 <X>\n    x();\n    // ADD終了 <X>\n    return 2;\n}\n";
        MemberDiff inside = diff(cls(left), cls(body));
        inside.pairs().get(0).takeRightBeforeComment("new のまま");
        eq("a region inside the member: it stays, the comment goes above the member", cls("// new のまま\n" + body), inside.result());
        MemberDiff around = diff(cls(left), cls("// MOD開始 <9>\n" + right + "// MOD終了 <9>\n"));
        around.pairs().get(0).takeRightBeforeComment("new のまま");
        eq("a region around the member: the comment goes right above the member", cls("// MOD開始 <9>\n// new のまま\n" + right + "// MOD終了 <9>\n"),
                around.result());

        MemberDiff crlf = diff("class A {\n\tvoid f() {\n\t\told();\n\t}\n}\n", "class A {\r\n\tvoid f() {\r\n\t\tfresh();\r\n\t}\r\n}\r\n");
        crlf.pairs().get(0).takeRightBeforeComment("a\nb");
        eq("indent and line ends of the right source", "class A {\r\n\t// a\r\n\t// b\r\n\tvoid f() {\r\n\t\tfresh();\r\n\t}\r\n}\r\n", crlf.result());
        String text = "class A {\n    String s() {\n        return \"\"\"\n            a\n              b\n            \"\"\";\n    }\n}\n";
        MemberDiff tb = diff("class A {\n    String s() {\n        return \"\";\n    }\n}\n", text);
        tb.pairs().get(0).takeRightBeforeComment("c");
        eq("the right member itself is not changed (a text block)", text.replace("    String s()", "    // c\n    String s()"), tb.result());
        MemberDiff bad = diff(cls(left), cls(right));
        throwsEx("the comment is checked", IllegalArgumentException.class, () -> bad.pairs().get(0).takeRightBeforeComment("/* open"));
    }

    // ---------------------------------------------------------------- 手動マージの調査

    private static void review() {
        String left = cls("void m() {\n    alpha(1);\n    keep1();\n    beta(leftValue, value);\n    keep2();\n    gammaLeft(config, timeout);\n    keep3();\n}\n");
        String right = cls("void m() {\n    alpha(2);\n    keep1();\n    beta(rightValue, value, extra);\n    keep2();\n    gammaRight(settings, retry);\n    keep3();\n}\n");
        String merged = cls("void m() {\n    alpha(1);\n    keep1();\n    beta(rightValue, value, extra);\n    keep2();\n    gammaLeft(config, timeout, more);\n    keep3();\n}\n");
        MergeReview r = MergeReview.of(JavaSource.parse(left), JavaSource.parse(right), JavaSource.parse(merged));
        eq("one changed member, three hunks", "1 3", r.members().size() + " " + r.members().get(0).hunks().size());
        List<HunkChoice> h = r.members().get(0).hunks();
        eq("hunk lines", "[    alpha(1);] [    alpha(2);] [    alpha(1);]", h.get(0).leftLines() + " " + h.get(0).rightLines() + " " + h.get(0).mergedLines());
        eq("hunk line numbers in the files", "3 3", h.get(0).leftLine() + " " + h.get(0).rightLine());
        eq("exact matches", "LEFT RIGHT null", h.get(0).exact() + " " + h.get(1).exact() + " " + h.get(2).exact());
        eq("choices", "LEFT RIGHT LEFT", h.get(0).choice() + " " + h.get(1).choice() + " " + h.get(2).choice());
        eq("scores of an exact match", "1.0 true", h.get(0).leftScore() + " " + (h.get(0).rightScore() < 1.0));
        eq("scores of a rewritten hunk", "true", String.valueOf(h.get(2).leftScore() > 0.5 && h.get(2).rightScore() < 0.3 && !h.get(2).widened()));
        eq("report", "true", String.valueOf(r.report().contains("A#m()") && r.report().contains("LEFT") && r.report().contains("RIGHT")));

        String both = cls("void m() {\n    alpha(2);\n    alpha(1);\n    keep1();\n    somethingElse(entirely);\n    keep2();\n    keep3();\n}\n");
        List<HunkChoice> b = MergeReview.of(JavaSource.parse(left), JavaSource.parse(right), JavaSource.parse(both)).members().get(0).hunks();
        eq("both, neither, and an empty result", "BOTH NEITHER NEITHER", b.get(0).choice() + " " + b.get(1).choice() + " " + b.get(2).choice());
        eq("merged lines of the empty result", "[]", b.get(2).mergedLines().toString());

        String moved = cls("void m() {\n    alpha(1);\n    keepChanged();\n    beta(leftValue, value);\n    keep2();\n    gammaRight(settings, retry);\n    keep3();\n}\n");
        List<HunkChoice> w = MergeReview.of(JavaSource.parse(left), JavaSource.parse(right), JavaSource.parse(moved)).members().get(0).hunks();
        eq("neighbour line missing in the merged text: widened", "true LEFT RIGHT", w.get(0).widened() + " " + w.get(1).choice() + " " + w.get(2).choice());

        String sideLeft = cls("void m() {\n    a();\n}\nvoid gone() {\n    x();\n}\n");
        MergeReview miss = MergeReview.of(JavaSource.parse(sideLeft), JavaSource.parse(cls("void m() {\n    b();\n}\nvoid gone() {\n    y();\n}\n")),
                JavaSource.parse(cls("void m() {\n    a();\n}\n")));
        eq("member that the merged text does not have", "[A#gone()] 1", miss.missingInMerged() + " " + miss.members().size());

        Similarity sim = Similarity.tfidf(JavaSource.parse(left), JavaSource.parse(right));
        eq("identical text", "1.0", String.valueOf(sim.score("beta(leftValue, value);", "beta( leftValue , value ) ;")));
        eq("nothing in common", "0.0", String.valueOf(sim.score("foo", "bar")));
        eq("empty text", "0.0", String.valueOf(sim.score("", "bar")));
        eq("comments are not terms", "1.0", String.valueOf(sim.score("a(); // note", "a();")));
        double fb = sim.idf("foo") * sim.idf("foo") / (Math.sqrt(sim.idf("foo") * sim.idf("foo") + sim.idf("alpha") * sim.idf("alpha"))
                * Math.sqrt(sim.idf("foo") * sim.idf("foo") + sim.idf("gammaLeft") * sim.idf("gammaLeft")));
        eq("cosine of tf-idf vectors", String.valueOf(Math.round(fb * 1e9)), String.valueOf(Math.round(sim.score("foo alpha", "foo gammaLeft") * 1e9)));
        eq("rare terms weigh more than common ones", "true", String.valueOf(sim.idf("gammaLeft") > sim.idf("alpha") && sim.idf("unseen") > sim.idf("gammaLeft")));
        eq("idf formula", String.valueOf(Math.log((1 + 2) / (1 + 2.0)) + 1), String.valueOf(sim.idf("alpha")));
    }

    // ---------------------------------------------------------------- フォルダーをまとめて調べる

    private static void folder() {
        try {
            java.nio.file.Path root = java.nio.file.Files.createTempDirectory("jmerge-test");
            String l = "package %s;\nclass %s {\n    void m() {\n        alpha(1);\n        keep();\n        beta(leftValue);\n    }\n}\n";
            String r = "package %s;\nclass %s {\n    void m() {\n        alpha(2);\n        keep();\n        beta(rightValue);\n    }\n}\n";
            String m = "package %s;\nclass %s {\n    void m() {\n        alpha(1);\n        keep();\n        beta(rightValue);\n    }\n}\n";
            write(root, "left/a/Foo.java", String.format(l, "a", "Foo"));
            write(root, "right/deep/a/Foo.java", String.format(r, "a", "Foo"));
            write(root, "merged/Foo.java", String.format(m, "a", "Foo"));
            write(root, "left/x/Dup.java", String.format(l, "x", "Dup").replace("alpha(1)", "other(9)"));
            write(root, "left/y/Dup.java", String.format(l, "y", "Dup"));
            write(root, "right/y/Dup.java", String.format(r, "y", "Dup"));
            write(root, "merged/sub/Dup.java", String.format(m, "y", "Dup"));
            write(root, "left/Lonely.java", String.format(l, "a", "Lonely"));
            write(root, "merged/Lonely.java", String.format(m, "a", "Lonely"));
            write(root, "left/Broken.java", String.format(l, "a", "Broken"));
            write(root, "right/Broken.java", String.format(r, "a", "Broken"));
            write(root, "merged/Broken.java", "class {");
            FolderReview f = FolderReview.of(root.resolve("left"), root.resolve("right"), root.resolve("merged"));
            eq("files in path order", "Broken.java Foo.java Lonely.java Dup.java",
                    f.files().stream().map(x -> x.merged().getFileName().toString()).collect(Collectors.joining(" ")));
            FolderReview.FileReview foo = f.files().get(1);
            eq("left and right are found by file name", "a/Foo.java deep/a/Foo.java",
                    root.resolve("left").relativize(foo.left()).toString().replace('\\', '/') + " "
                            + root.resolve("right").relativize(foo.right()).toString().replace('\\', '/'));
            eq("choices of a file", "LEFT RIGHT", foo.review().members().get(0).hunks().stream().map(h -> h.choice().toString())
                    .collect(Collectors.joining(" ")));
            eq("same name twice: the one with the same package", "y/Dup.java",
                    root.resolve("left").relativize(f.files().get(3).left()).toString().replace('\\', '/'));
            eq("no file on the right", "true", String.valueOf(f.files().get(2).review() == null
                    && f.files().get(2).problem().contains("right") && f.files().get(2).left() != null));
            eq("merged file that is not Java", "true", String.valueOf(f.files().get(0).review() == null && f.files().get(0).problem() != null));
            eq("counts", "2 2 0 0 0", f.counts().get(Choice.LEFT) + " " + f.counts().get(Choice.RIGHT) + " " + f.counts().get(Choice.BOTH)
                    + " " + f.counts().get(Choice.NEITHER) + " " + f.counts().get(Choice.UNCLEAR));
            eq("csv", "file,member,leftLine,rightLine,mergedLine,choice,exact,leftScore,rightScore,widened,problem|"
                            + "\"Foo.java\",\"Foo#m()\",4,4,4,LEFT,LEFT,1.0000,0.5000,false,",
                    f.csv().split("\n")[0] + "|" + f.csv().split("\n")[2].replaceAll("1\\.0000,0\\.\\d+", "1.0000,0.5000"));
            eq("csv rows", "7", String.valueOf(f.csv().split("\n").length));
            eq("report", "true", String.valueOf(f.report().contains("== 集計") && f.report().contains("差分ブロック 4")
                    && f.report().contains("LEFT 2 / RIGHT 2") && f.report().contains("調査できない 2")));
            write(root, "left/z/Dup.java", String.format(l, "y", "Dup"));
            eq("same name and same package twice: cannot decide", "true", String.valueOf(
                    FolderReview.of(root.resolve("left"), root.resolve("right"), root.resolve("merged")).files().get(3).problem().contains("left")));
            write(root, "sjis/left/S.java", "x");
            java.nio.file.Files.write(root.resolve("sjis/left/S.java"), String.format(l, "a", "S").replace("keep();", "keep(); // 日本語").getBytes("MS932"));
            java.nio.file.Files.createDirectories(root.resolve("sjis/right"));
            java.nio.file.Files.write(root.resolve("sjis/right/S.java"), String.format(r, "a", "S").replace("keep();", "keep(); // 日本語").getBytes("MS932"));
            java.nio.file.Files.createDirectories(root.resolve("sjis/merged"));
            java.nio.file.Files.write(root.resolve("sjis/merged/S.java"), String.format(m, "a", "S").replace("keep();", "keep(); // 日本語").getBytes("MS932"));
            eq("wrong encoding is reported", "true", String.valueOf(FolderReview.of(root.resolve("sjis/left"), root.resolve("sjis/right"),
                    root.resolve("sjis/merged")).files().get(0).problem().contains("--encoding")));
            eq("encoding can be given", "LEFT RIGHT", FolderReview.of(root.resolve("sjis/left"), root.resolve("sjis/right"),
                            root.resolve("sjis/merged"), Options.defaults(), java.nio.charset.Charset.forName("MS932")).files().get(0)
                    .review().members().get(0).hunks().stream().map(h -> h.choice().toString()).collect(Collectors.joining(" ")));
            try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.walk(root)) {
                s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void write(java.nio.file.Path root, String name, String text) throws java.io.IOException {
        java.nio.file.Path p = root.resolve(name);
        java.nio.file.Files.createDirectories(p.getParent());
        Compat.writeString(p, text);
    }

    // ---------------------------------------------------------------- 道具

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
