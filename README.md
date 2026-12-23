# jedit

Java ソースのメソッドや呼び出しを書き換える小さなライブラリ。ANTLR のトークン列に差分を当てるので、
書き換えた箇所以外は、空白・改行・コメントも含めて元のまま出力される
（`TokenStreamRewriter` と同じ考え方を、操作の登録順に左右されない `Rewriter` として実装している）。

メソッド単位の比較とマージ（`jmerge`）も同じプロジェクトにある。使い方は [docs/jmerge.md](docs/jmerge.md)。

## 使い方

```java
JavaSource src = JavaSource.parse(Paths.get("Foo.java"));

for (MethodEdit m : src.methods("calc")) {
    m.rename("compute");
    m.addParameter(1, "int scale");     // 元の 1 番目の前に追加
    m.removeParameter(0);               // 元の 0 番目を削除
    m.insertAtStart("log(\"enter\");");
}
for (CallEdit c : src.calls("calc")) {
    c.rename("compute");
    c.addArgument(1, "10");
    c.removeArgument(0);
}

Files.write(Paths.get("Foo.java"), src.text().getBytes(StandardCharsets.UTF_8));
```

| 対象 | 取得するメソッド | 操作 |
|---|---|---|
| メソッド宣言 | `src.methods()`、`src.methods("名前")` | `rename`、`addParameter`、`removeParameter`、`insertAtStart`、`insertAtEnd`、`replaceBody`、`remove` |
| コンストラクタ宣言 | `src.constructors("クラス名")` | 同上（`rename` を除く） |
| メソッド呼び出し | `src.calls()`、`src.calls("名前")` | `rename`、`addArgument`、`removeArgument` |
| `new` による生成 | `src.creations("クラス名")` | `addArgument`、`removeArgument` |

絞り込みには `name()`、`parameterCount()` / `argumentCount()`、`enclosingClassName()`、`text()`、`line()` が使える。

## 動作の仕様

- 引数の位置は、書き換え前の並びで数える。操作は記録され、`text()` でまとめて適用される。
- カンマは自動で追加し、余分なものは削除する。区切りの空白とインデントは周囲の書き方に合わせる。
- `text()` は結果を解析し直し、構文エラーになる書き換えなら `RewriteException` を投げる。入力の構文エラーは `JavaSyntaxException`。
- 型は見ない。同名で引数の個数も同じオーバーロードや、別クラスの同名メソッドの呼び出しは区別できない。
- `replaceBody` と `insertAtStart` / `insertAtEnd` は併用できない。

## そのほかにできること

| やりたいこと | 入口 | 詳しい説明 |
|---|---|---|
| 引数や戻り値の型、囲んでいるメソッドやクラスを読む | `c.arguments()`、`m.returnType()`、`node.enclosingMethod()` | [docs/edit.md](docs/edit.md) |
| 構文をクラス（`MethodCall`、`If` など）で読んで書き換える | `src.find(MethodCall.class)` | [docs/ast.md](docs/ast.md) |
| 構文木のノードを自由に探して書き換える | `src.findAll(種類)`、`m.statements()` | [docs/edit.md](docs/edit.md) |
| if / while / for を条件で選んで消す | `src.ifs().condition("DEBUG").remove()` | [docs/edit.md](docs/edit.md) |
| メンバーをほかのソースへコピーする | `newSrc.copy(m)`、`newSrc.copyInOrder(m)` | [docs/edit.md](docs/edit.md) |
| 宣言をコメントごと取り出す、置き換える | `m.declaration()`、`m.replaceDeclaration(code)` | [docs/edit.md](docs/edit.md) |
| 呼び出し先と型を解決して、書き換えの条件に使う | `new TypeResolver(db).resolve(src)` | [docs/resolve.md](docs/resolve.md)、[docs/symbol.md](docs/symbol.md) |
| メソッド単位で比較してマージする | `MemberDiff.of(left, right)` | [docs/jmerge.md](docs/jmerge.md) |

### 構文をクラスで扱う

見つけたものを `MethodCall` や `If` のようなクラスで読み、そのクラスから書き換える。
文法の型（`JavaParser.XxxContext`）を知らなくても使える。

```java
for (MethodCall c : src.find(MethodCall.class, x -> x.name().equals("wrap"))) {
    Expression r = c.receiver();                  // a.a.wrap(x) なら a.a。なければ null
    if (c.statement() != null) {
        c.statement().remove();                   // wrap(x); のような文は行ごと消す
    } else {
        c.replaceWith(c.arguments().get(0));      // 式の途中なら第一引数に置き換える。かっこは必要なら付く
    }
}
String result = src.text();
```

式は `jedit.ast.expr`、文は `jedit.ast.stmt`、宣言は `jedit.ast.decl`、そのほかは `jedit.ast` にある。
前からある編集 API（`JavaSource`、`Node`、`CallEdit`、`MethodEdit`、`FieldEdit` など）は `jedit` のまま。

### ノードで探して書き換える

```java
MethodEdit m = src.methods("execute").get(0);

for (Node s : m.statements()) {                        // 本体の文すべて（入れ子のブロックの中も）
    if (s.text().startsWith("total =")) {
        s.replace("total = a - b;");
        s.insertBefore("log(a);");
    }
}
src.ifs().condition("DEBUG").remove();                 // if (DEBUG) ... をすべて消す
```

### メンバーのコピー

2 つのソースを読み込み、片方のメソッド・コンストラクタ・フィールドの定義を、Javadoc やコメントごと、もう片方の同じ名前のクラスへコピーする。

```java
JavaSource oldSrc = JavaSource.parse(Paths.get("old/Foo.java"));
JavaSource newSrc = JavaSource.parse(Paths.get("new/Foo.java"));

for (MethodEdit m : oldSrc.methods("getTotal")) {
    boolean copied = newSrc.copy(m);                 // 既にあれば false（スキップ）
}
Files.write(Paths.get("new/Foo.java"), newSrc.text().getBytes(StandardCharsets.UTF_8));
```

### 型の解決

呼び出しがどのクラスのどのメソッドを指すか、戻り値の型は何かを調べて、書き換えの条件に使える。
先に JDK、jar、プロジェクトのソースの宣言を SQLite のシンボル表に登録しておく。

```java
try (SymbolDb db = SymbolDb.open(Paths.get("symbols.db"))) {
    db.indexJdk();
    db.indexJars(Arrays.asList(Paths.get("libs/foo.jar")));
    db.indexSources(Arrays.asList(Paths.get("src/main/java")));

    JavaSource src = JavaSource.parse(Paths.get("src/main/java/com/example/App.java"));
    Resolution r = new TypeResolver(db).resolve(src);
    for (CallEdit c : src.calls("calc")) {
        ResolvedMethod m = r.target(c);                        // 解決できなければ null
        if (m != null && m.owner().equals("com.example.Foo") && m.returnType().equals("int")) {
            c.rename("compute");                               // Foo の calc だけを改名
        }
    }
}
```

## ビルド

JDK 8 以上でビルドできる。ソースは Java 8 の文法と API だけを使っている。

```powershell
./gradlew build
```

コンパイルして、テスト（`editTests`、`astTests`、`resolveTests`、`mergeTests`）を実行し、`build/libs/jedit-1.0.jar` を作る。
依存する jar は `lib` フォルダーのものを使うので、ビルドにネットワークは要らない
（Gradle 本体 8.14.3 だけは、初回に `gradlew` がダウンロードする）。

| コマンド | 内容 |
|---|---|
| `./gradlew build` | コンパイル、テスト、jar |
| `./gradlew jar` | jar だけ作る |
| `./gradlew editTests` | 編集 API のテストだけ（`astTests`、`resolveTests`、`mergeTests` も同様） |
| `./gradlew generateParser` | 文法（`grammar/*.g4`）からパーサを作り直す |

自分のプログラムから使うときは、クラスパスに `build/libs/jedit-1.0.jar` と `lib` の jar を入れる。
編集 API だけなら `antlr-4.9.3-complete.jar` だけでよい。型の解決には sqlite-jdbc と slf4j、`jmerge` には java-diff-utils も要る。

コマンドラインのツール（`demo`、`tryFiles`、`index`、`resolve`、`review` など）と、JDK 8 で使うときの注意は [docs/build.md](docs/build.md) にある。

## 構成

| 場所 | 中身 |
|---|---|
| `grammar/` | grammars-v4 の Java 文法（無変更） |
| `src/main/java/jedit/` | 編集 API（書き換え、ノード、コピー）。`parser/JavaParserBase.java` は文法が要求する基底クラス |
| `src/main/java/jedit/ast/` | 構文のクラスの土台（`AstNode`）と、ファイルの先頭・型・アノテーションなど共通の部品。式は `expr/`、文は `stmt/`、宣言は `decl/` |
| `src/generated/java/jedit/parser/` | ANTLR が生成したパーサ（生成済み） |
| `src/main/java/jedit/symbols/` | シンボル表（SQLite）。JDK と jar は javac の宣言読み取り API、ソースは ANTLR で読む |
| `src/main/java/jedit/resolve/` | 式の型と呼び出し先の解決 |
| `src/main/java/jmerge/` | メソッド単位の比較とマージ。比較とマージは `diff/`、禁止領域は `region/`、手動マージの調査と類似度は `review/` |
| `src/test/java/jedit/EditTests.java`、`resolve/ResolveTests.java` | テスト。`resolve/JavacCheck.java` は javac の結果との比較 |
| `src/test/java/jedit/AstTests.java`、`src/test/resources/ast/AllSyntax.java` | 構文のクラスのテストと、すべての構文を含むソース（コンパイルはしない） |
| `src/test/java/jmerge/MergeTests.java` | `jmerge` のテスト |
| `docs/` | 詳しい説明（編集 API、構文のクラス、型の解決、`jmerge`、ビルド）と設計メモ |
| `lib/` | ANTLR、sqlite-jdbc、slf4j、java-diff-utils、Lombok（コンパイル用） |
| `samples/`、`src/main/java/jedit/demo/` | サンプル |
