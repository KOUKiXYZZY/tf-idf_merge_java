package jedit.demo;

import jedit.Compat;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.ast.expr.Assignment;

/** samples/Calc.java を書き換えて、結果を標準出力に出すサンプル。 */
public final class Demo {
    public static void main(String[] args) {
        JavaSource src = JavaSource.parse(java.nio.file.Paths.get(args.length > 0 ? args[0] : "samples/Calc.java"));

        // calc(int a, int b) を compute(int a, int b, int scale) にして、先頭に文を足す
        for (MethodEdit m : src.methods("calc")) {
            m.rename("compute");
            m.addParameter("int scale");
            m.insertAtStart("System.out.println(\"compute\");");
        }
        // 呼び出し側も合わせる
        for (CallEdit c : src.calls("calc")) {
            c.rename("compute");
            c.addArgument("1");
        }
        // 空のメソッドに文を足す
        for (MethodEdit m : src.methods("reset")) {
            m.insertAtStart("total = 0;");
        }
        // 構文のクラスで探す: total を更新している文の後ろに、表示を足す
        for (Assignment a : src.find(Assignment.class, x -> x.target().text().equals("total"))) {
            a.statement().insertAfter("System.out.println(total);");
        }

        Compat.utf8(System.out).print(src.text());
    }
}
