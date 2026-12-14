# jedit — ANTLR による Java 編集 API

Java ソースのメソッドと呼び出しを書き換える小さなライブラリ。ANTLR のトークン列に挿入・置換・削除の差分を当てる方式（`TokenStreamRewriter` と同じ考え方を、操作の登録順に左右されないよう `Rewriter` として自前で実装）で、書き換えた箇所以外は空白・改行・コメントを含めて元の記述のまま出力する。

## 使い方

```java
JavaSource src = JavaSource.parse(Path.of("Foo.java"));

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

Files.writeString(Path.of("Foo.java"), src.text());
```

| 対象 | 取り方 | 操作 |
|---|---|---|
| メソッド宣言 | `src.methods()`、`src.methods("名前")` | `rename`、`addParameter`、`removeParameter`、`insertAtStart`、`insertAtEnd`、`replaceBody`、`remove` |
| コンストラクタ宣言 | `src.constructors("クラス名")` | 同上（`rename` を除く） |
| メソッド呼び出し | `src.calls()`、`src.calls("名前")` | `rename`、`addArgument`、`removeArgument` |
| `new` による生成 | `src.creations("クラス名")` | `addArgument`、`removeArgument` |

絞り込みには `name()`、`parameterCount()` / `argumentCount()`、`enclosingClassName()`、`text()`、`line()` が使える。

## 決まり

- 引数の位置は、書き換え前の並びで数える。操作は記録され、`text()` でまとめて適用される。
- カンマは自動で補い、余りは消す。区切りの空白とインデントは周囲の書き方に合わせる。
- `text()` は結果を解析し直し、構文エラーになる書き換えなら `RewriteException` を投げる。入力の構文エラーは `JavaSyntaxException`。
- 型は見ない。同名で引数の個数も同じオーバーロードや、別クラスの同名メソッドの呼び出しは区別できない。
- `replaceBody` と `insertAtStart` / `insertAtEnd` は併用できない。

## 引数と戻り値の型を読む

```java
for (CallEdit c : src.calls("put")) {              // map.put("KEY", "VALUE");
    List<Node> args = c.arguments();               // 引数のノード（書かれた順）。なければ空
    if (args.size() == 2 && args.get(0).text().equals("\"KEY\"")) {
        String value = args.get(1).text();         // "VALUE"（引用符つきの、書かれたままの記述）
        args.get(1).replace("\"NEW\"");            // 書き換えにも使える
    }
}

for (MethodEdit m : src.methods()) {
    m.returnType();                                // int、void、List<String> など。コンストラクタなら null
}
```

見つけたノードがどのメソッドの中にあるかは、`enclosingMethod()` で取る。

```java
for (CallEdit c : src.calls("put")) {
    MethodEdit owner = c.node().enclosingMethod();   // 囲んでいるメソッドかコンストラクタ。メソッドの外なら null
    if (owner != null) {
        owner.name();        // run
        owner.signature();   // run(int)。コンストラクタは <init>(int)
    }
}
src.ifs().list().get(0).enclosingMethod();           // if 文などのノードからも同じ
```

どのクラスの中にあるかは、`enclosingClass()`（宣言のノード）と `enclosingClassName()`（名前）で取る。

```java
Node cls = c.node().enclosingClass();               // class / interface / enum / record の宣言。なければ null
c.node().enclosingClassName();                      // In（なければ空文字列）
cls.is(JavaParser.InterfaceDeclarationContext.class);   // 種類を見分ける
cls.enclosingClass();                               // もう 1 つ外側のクラス
```

- `enclosingClass()` は、いちばん近い名前のある型を返す。無名クラスの中なら、外側の名前のあるクラス。
  メソッドの中で宣言したクラスの中なら、そのクラス。注釈型（`@interface`）は対象外。
- `enclosingMethod()` は、いちばん近いメソッドを返す。無名クラスのメソッドの中ならそのメソッド
  （外側は `owner.node().enclosingMethod()` でもう一度たどる）。ラムダ式の中なら、ラムダ式を書いたメソッド。
  フィールドの初期値や初期化子の中は null。
- `arguments()` は式を取り出すだけで、値は計算しない（変数なら変数名、呼び出しなら呼び出しの記述が返る）。
- `returnType()` は宣言に書かれたままの文字列で、完全修飾名にはしない。
  完全修飾名が要るときは、型の解決の `ResolvedMethod.returnType()` / `Resolution.typeOf(call)` を使う。

## ノードで探して書き換える

「このメソッドのこの処理」のように、構文木の中を自由に探して、その場で書き換える。

```java
MethodEdit m = src.methods("execute").get(0);          // このメソッド定義

for (Node s : m.statements()) {                        // 本体の文すべて（入れ子のブロックの中も）
    if (s.text().startsWith("total =")) {              // この処理
        s.replace("total = a - b;");
        s.insertBefore("log(a);");
    }
}
// 式だけ差し替える
m.findAll(JavaParser.ExpressionContext.class, n -> n.text().equals("a + b")).forEach(n -> n.replace("a - b"));
// 呼び出しを含む文ごと消す
src.calls("debug").forEach(c -> c.node().ancestor(JavaParser.BlockStatementContext.class).remove());
```

- **探す**: `src.findAll(種類)` / `findAll(種類, 条件)`（ファイル全体）、`m.findAll(...)` / `m.statements()`（メソッドの中だけ）。
  `Node` からは `findAll`、`statements()`、`parent()`、`children()`、`ancestor(種類)`。`text()` は元の記述、`line()` は行番号。
- **種類**は ANTLR の文法の型（`jedit.parser.JavaParser` の `StatementContext`、`ExpressionContext`、`MethodCallContext` など）。
  `int x = 1;` のようなローカル変数の宣言は `StatementContext` ではないので、文を全部拾うときは `statements()`（`BlockStatementContext`）を使う。
- **書き換える**: `replace(code)`、`remove()`、`insertBefore(code)`、`insertAfter(code)`。
  - 複数行の code は、2 行目以降をそのノードの行のインデントに合わせる。`s.replace(s.text().replace("a", "b"))` のように
    元の記述を加工して戻すときは、すでに字下げされているのでそのまま使う（最後の行の字下げで見分ける）。
  - `remove()` は、その行にほかに何もなければ行ごと消す。行末のコメントは残す。上の行のコメントも残す。
  - `insertBefore` / `insertAfter` は、ノードが行の先頭にあれば新しい行として、行の途中なら同じ行に入れる。
- 置き換えた（消した）ノードの内側への編集は捨てられる（外側が勝つ）。`replace` と `remove` の両方を呼んだら `remove` が勝つ。
- 実引数や仮引数を消すときのコンマの始末はしない。そこは `CallEdit` / `MethodEdit` を使う。
- `call.node()`、`method.node()`、`field.node()`、`src.node(ctx)` で既存の編集対象や構文木から `Node` へ。型の解決とは `r.typeOf(node.context())` でつなぐ。

## if / while / for を条件で選んで消す

不要なコードを取り除くときに使う。条件に合う文を、`else` も中身も含めて文ごと消す。

```java
src.ifs().condition("DEBUG").remove();                      // if (DEBUG) ... をすべて消す（消した個数を返す）
src.whiles().conditionMatches("retry<\\d+").remove();       // 正規表現
src.fors().condition("int i = 0; i < 10; i++").remove();
src.ifs().condition("log.isDebugEnabled()").body("log.debug(msg);").remove();   // 中身も指定

m.ifs().condition("DEBUG").remove();                        // このメソッドの中だけ
List<Node> found = src.ifs().conditionMatches(".*==null").list();   // 消さずに一覧だけ
```

- **入口**: `ifs()`（`else if` の `if` も数える）、`whiles()`（`do-while` は含まない）、`fors()`（拡張 for 文を含む）。`JavaSource`、`MethodEdit`、`Node` から呼べる。
- **絞り込み**: `condition(code)`、`conditionMatches(正規表現)`、`body(code)`、`bodyMatches(正規表現)`、`where(条件)`。つなげたら、すべてに合うものだけ。
  - `condition` はかっこの中。`for` はかっこの中の全体（`int i = 0; i < n; i++` や `String s : list`）。
  - `body` は中身。本体がブロックなら `{ }` の内側と比べる。`if` の `else` 側は見ない。
  - **空白・改行・コメントを取り除いてから比べる。** `condition("i<10")` と `condition("i < 10")` は同じ。
    正規表現も、空白を取り除いた記述に当てる（`"retry < \\d+"` ではなく `"retry<\\d+"`。`int i` は `inti` になる）。正規表現は全体に一致したときだけ合う。
- **結果**: `remove()`、`list()`、`count()`。
- **消し方**: その行にほかに何もなければ行ごと消す。上の行のコメントは残す。
  - `else if` を消すときは、直前の `else` も一緒に消す。`if (a) {A} else if (b) {B} else {C}` で `b` の `if` を消すと `if (a) {A}` になる
    （`else {C}` は `b` の `if` の一部なので一緒に消える）。
  - 消す文がほかの文の波かっこなしの本体なら（`for (...) if (DEBUG) x();`）、`{}` に置き換える。
  - この 2 つは `Node.remove()` の決まりなので、`findAll` で見つけた文を `remove()` したときも同じ。
- 消した結果、空になった外側の文やメソッドは片付けない。

## メンバーのコピー

古い版と新しい版のように 2 つのソースを読み込み、片方のメソッド・コンストラクタ・フィールドの定義を、
Javadoc やコメントごともう片方の同じ名前のクラスへ写す。写し先に同じものが既にあれば写さない。

```java
JavaSource oldSrc = JavaSource.parse(Path.of("old/Foo.java"));
JavaSource newSrc = JavaSource.parse(Path.of("new/Foo.java"));

Pattern include = Pattern.compile("get.*|set.*");   // 写すもの
Pattern exclude = Pattern.compile(".*Internal");    // 除くもの
for (MethodEdit m : oldSrc.methods()) {
    if (include.matcher(m.name()).matches() && !exclude.matcher(m.name()).matches()) {
        boolean copied = newSrc.copy(m);             // 既にあれば false（スキップ）
    }
}
for (FieldEdit f : oldSrc.fields("total")) {
    newSrc.copy(f);
}
Files.writeString(Path.of("new/Foo.java"), newSrc.text());
```

- `src.fields()` / `src.fields(name)` — フィールド宣言（`FieldEdit`）。`int a, b;` は 1 つとして扱い、`names()` が `[a, b]`。`remove()` もできる。
- `copy(member)` — 写し元でそのメンバーを囲んでいるクラスと同じ名前のクラス（入れ子は `Outer.Inner`）へ写す。なければ `IllegalArgumentException`。
- `copy(member, "Outer.Inner")` — 入れ先のクラスを指定する。コンストラクタは、名前を入れ先のクラス名に直して写す。
- **既にあるかどうか**: メソッドは名前と仮引数の型の並び、コンストラクタは仮引数の型の並び、フィールドは名前（`int a, b;` はどれか 1 つでもあればスキップ）。
  型は書かれたままの文字列で比べる（空白は無視）。`List<String>` と `java.util.List<String>` は別物になる。
  写し先で `remove()` したものは「ない」、`rename()` したものは新しい名前で数える。先に写したものも数える。
- **写す範囲**: 修飾子・アノテーション・Javadoc と、空行を挟まずに直前に続くコメントから、本体の `}` または `;` まで。行末のコメント（`int a; // これ`）は含まない。
- **入れる位置**: フィールドは最後のフィールドの後（なければクラスの先頭）、メソッドとコンストラクタはクラスの最後。
- **書式**: インデントの深さと単位（空白 4 つ、タブなど）、改行コードは写し先に合わせる。
- **import は変更しない。** 写したコードが使う型の import は、別に用意する。
- 写し元は変更されない。

## 型の解決（`jedit.symbols` / `jedit.resolve`）

呼び出しがどのクラスのどのメソッドを指すか、戻り値の型は何かを調べて、書き換えの条件に使える。
最初に JDK、ライブラリ（jar）、プロジェクトのソースの宣言を SQLite のシンボル表に入れ、それを引いて解く。

```java
try (SymbolDb db = SymbolDb.open(Path.of("symbols.db"))) {
    db.indexJdk();                                             // 動かしている JDK（同じ版なら 2 回目以降は何もしない）
    db.indexJars(List.of(Path.of("libs/foo.jar")));            // 依存する jar はまとめて渡す
    db.indexSources(List.of(Path.of("src/main/java")));        // ソースのフォルダもまとめて渡す

    JavaSource src = JavaSource.parse(Path.of("src/main/java/com/example/App.java"));
    Resolution r = new TypeResolver(db).resolve(src);
    for (CallEdit c : src.calls("calc")) {
        ResolvedMethod m = r.target(c);                        // 決められなければ null
        if (m != null && m.owner().equals("com.example.Foo") && m.returnType().equals("int")) {
            c.rename("compute");                               // Foo の calc だけを改名
        }
    }
}
```

- `r.target(call)` — 呼び出し先の宣言（`owner()`、`name()`、`parameterTypes()`、`returnType()`、`origin()` = JDK / JAR / SOURCE）。`new` ならコンストラクタ。
- `r.typeOf(call)` — 式の型。型引数を当てはめたあとの型（`list.get(0)` なら `java.lang.String` など）。
- `r.receiverType(call)`、`r.signature(methodEdit)`、`r.reason(call)`（決められなかった理由）、`r.unresolved()`。
- 型は `java.util.Map<java.lang.String, java.util.List<java.lang.Integer>>` の形の文字列。入れ子の型は `java.util.Map.Entry`。

決まり:

- **決めきれないときは null（不明）を返す。** 推測で埋めない。型の一部だけ不明なら、その部分が `?` になる（`new ArrayList<>()` は `java.util.ArrayList<?>`）。
- ラムダ式の仮引数の型は決めない（`list.forEach(x -> x.foo())` の `x.foo()` は不明。`forEach` 自体は決まる）。
- 代入先や渡す先の型からの推論はしない。そこに左右される型引数は `?` になる（`List<Object> a = List.of("x")` の右辺は `java.util.List<?>`）。
- jar を渡していないライブラリのクラスを継承しているクラスでは、受け継いだかもしれないメンバーを決めない（自分で宣言していて型が完全に一致するものだけ決める）。
- Lombok などが生成するメンバー、ローカルクラス・無名クラスが自分で宣言したメンバーは扱わない。
- jar を入れ替えたら、シンボル表を作り直す（ソース側に書いた型名の解決が古いまま残るため）。ソースは 1 つでも変わると、渡したもの全部を読み直す。

コマンド:

```powershell
./index.ps1 symbols.db --jdk --jar C:\path\to\libs --src C:\path\to\src   # シンボル表を作る（--jar はフォルダなら中の jar すべて）
./index.ps1 symbols.db --show "java.util.List#get"                         # 表の中身を見る
./resolve.ps1 symbols.db C:\path\to\src                                    # 解決できた割合と、できなかった理由
./resolve.ps1 symbols.db --calls C:\path\to\App.java                       # 呼び出し 1 つごとの結果（--unresolved なら不明のものだけ）
./check.ps1 symbols.db --cp C:\path\to\libs C:\path\to\src                 # 解決器の答えを javac の答えと突き合わせる（テスト用）
```

## 宣言をまるごと扱う

メソッド・コンストラクタ・フィールドの宣言を、直前に続くコメントごと取り出したり置き換えたりする
（`jmerge` が使っている口）。

```java
MethodEdit m = src.methods("calc").get(0);
m.signature();                  // calc(int,String)。コンストラクタは <init>(int)
m.classPath();                  // Outer.Inner。無名クラスやメソッドの中のクラスなら null
Declaration d = m.declaration();
d.text();                       // 直前に続くコメントから末尾まで。字下げは取り除いてあり、改行は \n
d.firstLine(); d.lastLine();    // ファイルでの行
d.indent(); d.indentUnit();     // 宣言の字下げと、その単位

m.replaceDeclaration(code);     // 宣言を code に置き換える（字下げと改行はソースに合わせる）
m.removeDeclaration();          // 宣言の範囲ちょうどを消す
```

`FieldEdit` にも `declaration()` / `classPath()` / `replaceDeclaration` / `removeDeclaration` がある。

- `src.detachComments(text -> ...)`: 条件に合うコメントを、メンバーの「直前に続くコメント」に含めない。
- `src.shiftInsertions(line -> ...)`: `copy` で足す位置（行）をずらす。

## メソッド単位の比較とマージ

別プロジェクト [jmerge](jmerge/README.md) にある。

## ビルドと実行

JDK 8 以上でビルドできる（ソースは Java 8 の文法と API だけを使っている）。
JDK は `JAVA_HOME`、なければ `PATH` の `javac` を使う。

### Gradle

```powershell
./gradlew build
```

コンパイルして、テスト（`editTests`、`resolveTests`、`:jmerge:mergeTests`）を実行し、`build/libs` と `jmerge/build/libs` に jar を作る。
依存する jar は `lib` フォルダーのものを使うので、ビルドにネットワークは要らない
（Gradle 本体 8.14.3 だけは、初回に `gradlew` がダウンロードする）。

| コマンド | 内容 |
|---|---|
| `./gradlew build` | コンパイル、テスト、jar |
| `./gradlew jar` | jar だけ作る |
| `./gradlew editTests` | 編集 API のテストだけ（`resolveTests`、`:jmerge:mergeTests` も同様） |
| `./gradlew generateParser` | 文法（`grammar/*.g4`）からパーサを作り直す（Java 11 以上が必要） |

### PowerShell のスクリプト

```powershell
./test.ps1       # ビルドしてテスト（編集 API と型の解決）
./run-demo.ps1   # samples/Calc.java を書き換えて表示
./try-files.ps1 C:\path\to\project   # 実ファイルで解析・往復・書き換えを試す（読むだけ）
```

### JDK 8 で使うときの注意

- パーサは生成済みのもの（`src/generated/java`）を置いてある。ANTLR 4.13.2 の生成ツールは Java 11 以上が必要なので、
  文法を変えたときだけ、Java 11 以上で `./gradlew generateParser`（または `./build.ps1 -Generate`）を実行する。
  生成されたパーサと ANTLR の実行時ライブラリは Java 8 で動く。
- 型の解決（`db.indexJdk()`、`db.indexJars()`）と `JavacCheck` は javac を使うので、JRE ではなく JDK が要る。
  JDK 8 では `lib/rt.jar` のクラスを、Java 9 以降ではモジュールのクラスを索引に入れる。
- Java 9 以降の API（`List.of`、`String.strip`、`Files.readString` など）の代わりは `jedit.Compat` にまとめてある。

`try-files.ps1` はフォルダ、`.java`、`.zip` を受け取り、各ファイルで「解析 → 無変更での往復 → 引数の追加・削除、改名、文の挿入、メソッド削除 → 結果の再解析」を行って件数を報告する。ファイルには書き戻さない。

自分のプログラムから使うときは、クラスパスに `build/libs/jedit-1.0.jar`（スクリプトでビルドした場合は `build/classes`）と `lib` の jar を入れる（編集 API だけなら `antlr-4.13.2-complete.jar` だけでよい。型の解決には sqlite-jdbc と slf4j も要る）。

## 構成

- `grammar/` — grammars-v4 の Java 文法（無変更）
- `src/main/java/jedit/` — 編集 API（書き換え、ノード、コピー）。`parser/JavaParserBase.java` は文法が要求する基底クラス
- `src/generated/java/jedit/parser/` — ANTLR が生成したパーサ（生成済み）
- `src/main/java/jedit/symbols/` — シンボル表（SQLite）。JDK と jar は javac の宣言読み取り API、ソースは ANTLR で読む
- `src/main/java/jedit/resolve/` — 式の型と呼び出し先の解決
- `src/test/java/jedit/EditTests.java`、`src/test/java/jedit/resolve/ResolveTests.java` — テスト。`JavacCheck.java` は javac との突き合わせ
- `lib/` — ANTLR、sqlite-jdbc、slf4j
- `samples/`、`src/main/java/jedit/demo/` — サンプル
