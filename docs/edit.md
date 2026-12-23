# 編集 API の詳しい説明

[README](../README.md) の「使い方」に書いた基本の操作のほかに、`jedit` でできることと、その細かい決まり。
構文をクラスで扱う方法は [ast.md](ast.md)、型の解決は [resolve.md](resolve.md) にある。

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

`arguments()` は式を取り出すだけで、値は計算しない（変数なら変数名、呼び出しなら呼び出しの記述が返る）。
`returnType()` は宣言に書かれたままの文字列。完全修飾名が要るときは、型の解決の `ResolvedMethod.returnType()` や `Resolution.typeOf(call)` を使う。

どのメソッドやクラスの中にあるかも調べられる。

```java
for (CallEdit c : src.calls("put")) {
    MethodEdit owner = c.node().enclosingMethod();   // 囲んでいるメソッドかコンストラクタ。メソッドの外なら null
    if (owner != null) {
        owner.name();        // run
        owner.signature();   // run(int)。コンストラクタは <init>(int)
    }

    Node cls = c.node().enclosingClass();               // class / interface / enum / record の宣言。なければ null
    c.node().enclosingClassName();                      // In（なければ空文字列）
    cls.is(JavaParser.InterfaceDeclarationContext.class);   // 種類を見分ける
    cls.enclosingClass();                               // もう 1 つ外側のクラス
}
src.ifs().list().get(0).enclosingMethod();           // if 文などのノードからも同じ
```

- `enclosingMethod()` は、いちばん近いメソッド。無名クラスのメソッドの中ならそのメソッドで、
  その外側は `owner.node().enclosingMethod()` でたどる。ラムダ式の中なら、ラムダ式を書いたメソッド。
  フィールドの初期値や初期化子の中は null。
- `enclosingClass()` は、いちばん近い名前のある型。無名クラスの中なら外側の名前のあるクラス、
  メソッドの中で宣言したクラスの中ならそのクラス。注釈型（`@interface`）は対象外。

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

ファイル全体から探すなら `src.findAll(種類)` / `findAll(種類, 条件)`、メソッドの中だけなら `m.findAll(...)` / `m.statements()`。
`Node` からは `findAll`、`statements()`、`parent()`、`children()`、`ancestor(種類)` でたどれる。`text()` は元の記述、`line()` は行番号。

種類は ANTLR の文法の型（`jedit.parser.JavaParser` の `StatementContext`、`ExpressionContext`、`MethodCallContext` など）。
`int x = 1;` のようなローカル変数の宣言は `StatementContext` ではないので、文を全部拾うときは `statements()`（`BlockStatementContext`）を使う。

書き換えは `replace(code)`、`remove()`、`insertBefore(code)`、`insertAfter(code)`。

- 複数行の code は、2 行目以降をそのノードの行のインデントに合わせる。`s.replace(s.text().replace("a", "b"))` のように
  元の記述を加工して戻すときは、すでにインデントされているのでそのまま使う（最後の行のインデントで見分ける）。
- `remove()` は、その行にほかに何もなければ行ごと消す。行末のコメントと上の行のコメントは残す。
- `insertBefore` / `insertAfter` は、ノードが行の先頭にあれば新しい行として、行の途中なら同じ行に入れる。
- 置き換えた（消した）ノードの内側への編集は捨てられる。`replace` と `remove` の両方を呼んだら `remove` が優先される。
- 実引数や仮引数を消すときのカンマの調整はしない。その場合は `CallEdit` / `MethodEdit` を使う。

既存の編集対象や構文木から `Node` へは `call.node()`、`method.node()`、`field.node()`、`src.node(ctx)`。型の解決とは `r.typeOf(node.context())` でつなぐ。
逆向きは `node.call()` で、種類で見つけた呼び出し（`MethodCallContext`、`new` なら `CreatorContext`）から `CallEdit` へ移る。
呼び出しそのものでないノード（それを含む式や文など）なら null。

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

検索は `ifs()`、`whiles()`、`fors()` で始める。`JavaSource`、`MethodEdit`、`Node` から呼べる。
`ifs()` は `else if` の `if` も数える。`whiles()` に `do-while` は含まない。`fors()` は拡張 for 文を含む。

絞り込みは `condition(code)`、`conditionMatches(正規表現)`、`body(code)`、`bodyMatches(正規表現)`、`where(条件)`。
つなげたら、すべての条件に合うものだけが残る。結果は `remove()`、`list()`、`count()` で受け取る。

- `condition` はかっこの中。`for` はかっこの中の全体（`int i = 0; i < n; i++` や `String s : list`）。
- `body` は中身。本体がブロックなら `{ }` の内側と比べる。`if` の `else` 側は見ない。
- 空白・改行・コメントを取り除いてから比べる。`condition("i<10")` と `condition("i < 10")` は同じ。
  正規表現も、空白を取り除いた記述に対して照合する（`"retry < \\d+"` ではなく `"retry<\\d+"`。`int i` は `inti` になる）。
  正規表現は全体に一致したときだけ該当する。

消すときは、その行にほかに何もなければ行ごと消す。上の行のコメントは残す。

- `else if` を消すときは、直前の `else` も一緒に消す。`if (a) {A} else if (b) {B} else {C}` で `b` の `if` を消すと `if (a) {A}` になる
  （`else {C}` は `b` の `if` の一部なので一緒に消える）。
- 消す文がほかの文の波かっこなしの本体なら（`for (...) if (DEBUG) x();`）、`{}` に置き換える。
- この 2 つは `Node.remove()` の仕様なので、`findAll` で見つけた文を `remove()` したときも同じ。
- 消した結果、空になった外側の文やメソッドは削除しない。

## メンバーのコピー

古い版と新しい版のように 2 つのソースを読み込み、片方のメソッド・コンストラクタ・フィールドの定義を、
Javadoc やコメントごと、もう片方の同じ名前のクラスへコピーする。コピー先に同じものが既にあればコピーしない。

```java
JavaSource oldSrc = JavaSource.parse(Paths.get("old/Foo.java"));
JavaSource newSrc = JavaSource.parse(Paths.get("new/Foo.java"));

Pattern include = Pattern.compile("get.*|set.*");   // コピーするもの
Pattern exclude = Pattern.compile(".*Internal");    // 除外するもの
for (MethodEdit m : oldSrc.methods()) {
    if (include.matcher(m.name()).matches() && !exclude.matcher(m.name()).matches()) {
        boolean copied = newSrc.copy(m);             // 既にあれば false（スキップ）
    }
}
for (FieldEdit f : oldSrc.fields("total")) {
    newSrc.copy(f);
}
Files.write(Paths.get("new/Foo.java"), newSrc.text().getBytes(StandardCharsets.UTF_8));
```

- `src.fields()` / `src.fields(name)` はフィールド宣言（`FieldEdit`）を返す。`int a, b;` は 1 つとして扱い、`names()` が `[a, b]`。`remove()` もできる。
- `copy(member)` は、コピー元でそのメンバーを囲んでいるクラスと同じ名前のクラス（入れ子は `Outer.Inner`）へコピーする。なければ `IllegalArgumentException`。
- `copy(member, "Outer.Inner")` は、コピー先のクラスを指定する。コンストラクタは、名前をコピー先のクラス名に直してコピーする。
- import は変更しない。コピーしたコードが使う型の import は、別に追加する。コピー元も変更されない。

| 項目 | 決まり |
|---|---|
| 既にあるかどうか | メソッドは名前と仮引数の型の並び、コンストラクタは仮引数の型の並び、フィールドは名前で判定する（`int a, b;` はどれか 1 つでもあればスキップ）。型は書かれたままの文字列で比べる（空白は無視）ので、`List<String>` と `java.util.List<String>` は別の型になる。コピー先で `remove()` したものは「ない」、`rename()` したものは新しい名前で判定する。先にコピーしたものも判定に含める |
| コピーする範囲 | 修飾子・アノテーション・Javadoc と、空行を挟まずに直前に続くコメントから、本体の `}` または `;` まで。行末のコメント（`int a; // これ`）は含まない |
| 挿入する位置 | フィールドは最後のフィールドの後（なければクラスの先頭）、メソッドとコンストラクタはクラスの最後 |
| 書式 | インデントの深さと単位（空白 4 つ、タブなど）、改行コードはコピー先に合わせる |

### 並び順を合わせる

`copyInOrder(member)` / `copyInOrder(member, "Outer.Inner")` は、挿入する位置をコピー元での定義の順番に合わせる。
それ以外は `copy` と同じ。

1. コピー元でそのメンバーより前にあるメンバーのうち、コピー先にもあるものを近い順に 3 つまで見る。
   コピー先で、その 3 つのどれよりも後ろになる位置（3 つのうち、コピー先でいちばん後ろにあるものの直後）に入れる。
2. 前に 1 つもなければ、後ろにあるメンバーを同じように 3 つまで見て、そのどれよりも前に入れる。
3. どちらもなければ、`copy` と同じ位置に入れる。

3 つまで見るのは、コピー先の並びがコピー元と少し違っていても、前後の関係をできるだけ保つため。
たとえばコピー元が `b, c, d, x`、コピー先が `b, d, c` のとき、直前の `d` だけを見ると `b, d, x, c` になるが、
3 つ見ると `b, d, c, x` になり、`x` は `b`、`c`、`d` のどれよりも後ろになる。

続けて並んでいるメンバーを複数コピーしたときは、呼んだ順に関係なく、コピー元での順に並ぶ。
フィールドどうしが隣り合うときは空行を入れず、それ以外は 1 行あける。コピー先に既にあるメンバーの並びは変えない。

## 宣言をまるごと扱う

メソッド・コンストラクタ・フィールドの宣言を、直前に続くコメントごと取り出したり置き換えたりする。`jmerge` が使っている API。

```java
MethodEdit m = src.methods("calc").get(0);
m.signature();                  // calc(int,String)。コンストラクタは <init>(int)
m.classPath();                  // Outer.Inner。無名クラスやメソッドの中のクラスなら null
Declaration d = m.declaration();
d.text();                       // 直前に続くコメントから末尾まで。インデントは取り除いてあり、改行は \n
d.firstLine(); d.lastLine();    // ファイルでの行
d.indent(); d.indentUnit();     // 宣言のインデントと、その単位

m.replaceDeclaration(code);     // 宣言を code に置き換える（インデントと改行はソースに合わせる）
m.removeDeclaration();          // 宣言の範囲ちょうどを消す
```

`FieldEdit` にも `declaration()` / `classPath()` / `replaceDeclaration` / `removeDeclaration` がある。

`src.detachComments(text -> ...)` は、条件に合うコメントをメンバーの「直前に続くコメント」に含めないようにする。
`src.shiftInsertions(line -> ...)` は、`copy` で挿入する位置（行）をずらす。
