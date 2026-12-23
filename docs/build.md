# コマンドラインのツールと、JDK 8 で使うときの注意

ビルドのしかたは [README](../README.md) の「ビルド」にある。

## コマンドラインのツール

引数は `--args="..."` にまとめて渡す。相対パスは、プロジェクトのルートのフォルダーから見たものになる。
パスの区切りは `/` で書く（`\` は引用符の中でエスケープとして扱われることがある）。

| コマンド | 内容 |
|---|---|
| `./gradlew demo` | `samples/Calc.java` を書き換えて表示 |
| `./gradlew tryFiles --args="C:/path/to/project"` | 実ファイルで解析と書き換えを試す（ファイルは変更しない） |
| `./gradlew index --args="..."`、`resolve`、`javacCheck` | 型の解決（[resolve.md](resolve.md)） |
| `./gradlew review --args="..."` | 手動マージの結果を調べる（[jmerge.md](jmerge.md)） |

Gradle を通さずに直接起動することもできる。何度も実行するときは、こちらのほうが速い。

```powershell
java -cp "build/libs/jedit-1.0.jar;lib/*" jedit.demo.TryFiles C:\path\to\project
```

`tryFiles` はフォルダー、`.java`、`.zip` を受け取り、ファイルごとに次の 4 つを順に確かめて件数を表示する。
解析できるか。何も変更せずに文字列へ戻したとき、元と 1 文字も違わないか。
引数の追加・削除、改名、文の挿入、メソッド削除ができるか。書き換えた結果をもう一度解析できるか。

## JDK 8 で使うときの注意

- ANTLR は 4.9.3 を使っている。生成ツールまで Java 8 で動く最後の版（4.10 以降は Java 11 以上が必要）。
- パーサは生成済みのもの（`src/generated/java`）を置いてあるので、普段のビルドでは生成しない。
  文法を変えたときだけ `./gradlew generateParser` を実行する（Java 8 でも動く）。
- 型の解決（`db.indexJdk()`、`db.indexJars()`）と `JavacCheck` は javac を使うので、JRE ではなく JDK が要る。
  JDK 8 では `lib/rt.jar` のクラスを、Java 9 以降ではモジュールのクラスをシンボル表に登録する。
- 値を持つだけのクラス（Java 16 以降なら record で書くもの）は、Lombok の `@lombok.Value` で書いてある。
  `lombok.config` でアクセサを `name()` の形にしている（`getName()` ではない）。Lombok はコンパイルのときだけ使い、
  できた jar には入らない。IDE で開くときは、IDE の Lombok 対応を有効にする。
- Java 9 以降の API（`List.of`、`String.strip`、`Files.readString` など）の代わりは `jedit.Compat` にまとめてある。
