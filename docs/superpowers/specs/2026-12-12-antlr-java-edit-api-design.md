# ANTLR による Java 編集 API 設計（短縮版）

日付: 2026-12-12

## 目的

ANTLR で Java ソースを解析し、メソッドの書き換えと引数の個数の変更を行う。書き換えた箇所以外は、空白・改行・コメントを含めて元の記述のまま出力する。

## 検討した作り方

1. **書き換えごとにリスナーを書く**: 単純だが、カンマや空白の処理を毎回書くことになる。
2. **薄い編集 API**: メソッドと呼び出しを探して操作する小さなライブラリ。中身は `TokenStreamRewriter`。
3. **変更できる構文木＋記述を保つ出力**: 汎用的だが規模が大きい。

利用者は **2** を選んだ。

## できること

| 対象 | 操作 |
|---|---|
| メソッド宣言 `src.methods("名前")` | `rename`、`addParameter(i, 断片)`、`removeParameter(i)`、`insertAtStart(文)`、`insertAtEnd(文)`、`replaceBody(断片)`、`remove()` |
| メソッド呼び出し `src.calls("名前")` | `rename`、`addArgument(i, 断片)`、`removeArgument(i)` |
| コンストラクタ宣言 `src.constructors("クラス名")` | 仮引数と本体について、メソッド宣言と同じ操作 |
| `new` による生成 `src.creations("クラス名")` | `addArgument`、`removeArgument` |

- 絞り込み用に、各対象は `name()`、`parameterCount()` / `argumentCount()`、`enclosingClassName()`、`text()`（元の記述）を返す。
- 結果は `src.text()` で取り出す。

```java
JavaSource src = JavaSource.parse(Path.of("Foo.java"));

for (MethodEdit m : src.methods("calc")) {
    m.rename("compute");
    m.addParameter(1, "int scale");
    m.removeParameter(0);
    m.insertAtStart("log(\"enter\");");
}
for (CallEdit c : src.calls("calc")) {
    c.rename("compute");
    c.addArgument(1, "10");
    c.removeArgument(0);
}

Files.writeString(Path.of("Foo.java"), src.text());
```

## 決めごと

- **位置は元のソース基準**: `addParameter(i, …)` と `removeParameter(i)` の `i` は、書き換え前の並びでの位置を指す。操作は記録しておき、`text()` でまとめて適用する。上の例は「元の 0 番目を消し、元の 1 番目の前に追加する」という意味になる。同じ位置に複数回追加したら、呼んだ順に並ぶ。
- **カンマと空白**: 追加・削除で必要なカンマは自動で補い、余るカンマは消す。区切りの空白は、そのリストに既にある書き方に合わせる（手本がなければ空白 1 つ）。空のリストへの追加、全要素の削除も扱う。
- **文の挿入**: メソッド本体の既存の文からインデントをコピーする。本体が空なら、メソッドの行のインデントに 1 段足す。改行コードはファイルに合わせる。
- **メソッドの削除**: 直前の改行・インデント・Javadoc ごと消す。
- **エラー**: 入力に構文エラーがあれば解析時に例外。`text()` は出力を解析し直し、構文エラーになる書き換え（断片の書き間違いなど）なら例外を投げる。位置が範囲外の操作は、呼んだ時点で例外。

## やらないこと

- 型の解決。絞り込みは名前・引数の個数・囲んでいるクラス名で行う。同名で引数の個数も同じオーバーロードは区別できない。
- メソッドと呼び出し以外の構文の編集、整形、複数ファイルをまたぐ解析。
- 1 つのメソッドに `replaceBody` と `insertAtStart` を両方かける、といった重なる操作（例外にする）。

## 環境と構成

- Windows、JDK 21 を使う（`java` コマンドは Java 8 を指すので、JDK 21 をフルパスで呼ぶ）。ビルドツールはないので、`javac` を呼ぶスクリプトでビルドする。
- 外部から取得するもの:
  - `antlr-4.13.2-complete.jar`（antlr.org）
  - `JavaLexer.g4`、`JavaParser.g4`（GitHub antlr/grammars-v4 の `java/java`。変更せずに使う）
- テストは追加の依存なしで、結果を照合する小さな `main` として書く。

```
grammar/   JavaLexer.g4, JavaParser.g4
lib/       antlr-4.13.2-complete.jar
src/main/java/jedit/        ライブラリ本体
src/main/java/jedit/demo/   サンプルの main
src/test/java/jedit/        テスト
samples/   サンプルの入力
build.ps1  パーサ生成とコンパイル
test.ps1   テスト実行
```

## 確認方法

- 何も操作しなければ、出力が入力と完全一致する（コメント、タブ、CRLF を含むサンプルで確認）。
- 各操作について、出力が期待する文字列と完全一致する。境界（先頭・末尾・唯一の要素・空のリスト、コメントが隣にある場合）を含める。
- 書き換え後の出力が、構文エラーなしで解析し直せる。
