package jedit.demo;

import jedit.Compat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jedit.JavaSource;

/**
 * 実ファイル（Desktop\ANTLR\samples\Sample.java）への書き換え例。
 * 引数: 入力ファイル、出力ファイル。入力には書き戻さない。
 */
public final class RealSample {
    public static void main(String[] args) throws IOException {
        JavaSource src = JavaSource.parse(java.nio.file.Paths.get(args[0]));

        // 1. メソッドの改名と、呼び出し側の追従
        src.methods("getValue").forEach(m -> m.rename("currentValue"));
        src.calls("getValue").forEach(c -> c.rename("currentValue"));

        // 2. 仮引数の追加と、本体の末尾への文の追加
        src.methods("setValue").forEach(m -> m
                .addParameter("boolean notify")
                .insertAtEnd("if (notify) {\n    counter++;\n}"));

        // 3. コンストラクタの仮引数を増やし、new の実引数も合わせる
        src.constructors("Sample").forEach(m -> m
                .addParameter("List<String> tags")
                .insertAtEnd("this.tags = tags;"));
        src.creations("Sample").forEach(c -> c.addArgument("List.of()"));

        // 4. インターフェースのメソッド: 先頭に仮引数を追加
        src.methods("greet").forEach(m -> m.addParameter(0, "String title"));

        Compat.writeString(java.nio.file.Paths.get(args[1]), src.text(), StandardCharsets.UTF_8);
    }
}
