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

## 構文をクラスで扱う

見つけたものを `MethodCall` や `If` のようなクラスで読み、そのクラスから書き換える。
文法の型（`JavaParser.XxxContext`）を知らなくても使える。

```java
import jedit.JavaSource;
import jedit.ast.expr.Expression;
import jedit.ast.expr.MethodCall;
import jedit.ast.stmt.If;
```

```java
for (MethodCall c : src.find(MethodCall.class, x -> x.name().equals("wrap"))) {
    Expression r = c.receiver();                  // a.a.wrap(x) なら a.a。なければ null
    if (c.statement() != null) {
        c.statement().remove();                   // wrap(x); のような文は行ごと消す
    } else {
        c.replaceWith(c.arguments().get(0));      // 式の途中なら第一引数に置き換える。かっこは必要なら付く
    }
}
for (If s : src.find(If.class)) {
    s.condition();                                // Expression
    s.thenBranch();                               // Statement
    s.elseBranch();                               // なければ null
}
String result = src.text();
```

クラスは種類ごとのパッケージに分かれている。

| 分類 | パッケージ | クラス |
|---|---|---|
| 式（`Expression`） | `jedit.ast.expr` | `MethodCall`、`ConstructorCall`、`ObjectCreation`、`ArrayCreation`、`ArrayInitializer`、`Name`、`FieldAccess`、`This`、`Super`、`Literal`、`ClassLiteral`、`Parenthesized`、`ArrayAccess`、`Unary`、`Binary`、`Assignment`、`InstanceOf`、`Conditional`、`Cast`、`Lambda`、`MethodReference`、`SwitchExpression`。部品は `MatchPattern` |
| 文（`Statement`） | `jedit.ast.stmt` | `Block`、`LocalVariable`、`LocalTypeStatement`、`ExpressionStatement`、`If`、`For`、`ForEach`、`While`、`DoWhile`、`Try`、`Switch`、`Synchronized`、`Return`、`Throw`、`Yield`、`Break`、`Continue`、`Assert`、`Labeled`、`Empty`。部品は `CatchClause`、`Resource`、`SwitchCase` |
| 宣言（`Decl`） | `jedit.ast.decl` | 型の宣言（`TypeDecl`）の `ClassDecl`、`InterfaceDecl`、`EnumDecl`、`RecordDecl`、`AnnotationDecl`。メンバーの `MethodDecl`、`ConstructorDecl`、`FieldDecl`、`Initializer`、`EnumConstant`、`AnnotationMember` |
| そのほか | `jedit.ast` | `AstNode`、`CompilationUnit`、`PackageDecl`、`ImportDecl`、`Type`、`TypeParameter`、`Annotation`、`Parameter`、`Variable` |

前からある編集 API（`JavaSource`、`Node`、`CallEdit`、`MethodEdit`、`FieldEdit` など）はパッケージ `jedit` のまま。
クラスごとの読み取りのメソッドと、文法のどのノードを指すかは、設計メモ
[docs/superpowers/specs/2026-12-15-ast-classes-design.md](docs/superpowers/specs/2026-12-15-ast-classes-design.md) の「クラスの一覧」にある。

説明が「内部用。」で始まるメソッドやクラス（`AstExpressions`、`JavaSource.astTree()` など）は、
パッケージをまたいでライブラリの中で使うために公開しているもので、利用者が呼ぶものではない。

### 探す

- `src.ast()` はファイル全体の `CompilationUnit`。`src.find(クラス)` と `find(クラス, 条件)` は `src.ast().find(...)` と同じ。
  `Expression.class` や `Statement.class` のような親のクラスも渡せる。
- どのクラスにも `find`（自分自身は含まない）、`parent()`、`children()`、`enclosing(クラス)`（いちばん近い祖先）、
  `text()`（元の記述）、`line()`（行番号）、`node()`（指すノードの `Node`）がある。
- `find` は出てくる順に返す。同じ位置から始まるものは外側が先（`a.b().c()` なら `c` の呼び出しが先、`b` の呼び出しが後）。
- 同じ構文には、常に同じオブジェクトを返す。読み取りは、部品があればそのクラス、なければ null。並びは `List`（なければ空）。

### 書き換える

記録だけして、`src.text()` でまとめて適用する。

- `replace(code)` は、記述を code に置き換える（`Node.replace` と同じ決まり）。
- `replaceWith(ほかの AstNode)` は、その元の記述で置き換える。式を式で置き換えて意味が変わるなら、かっこで囲む
  （`wrap(a + b) * 2` の `wrap(a + b)` を `a + b` にすると `(a + b) * 2`）。引数、添字、かっこの中、条件、初期値の位置では囲まない。
- `remove()` は、種類によって消し方が違う。
  - 文は `Node.remove()` と同じ。
  - メソッド・コンストラクタ・フィールド・型の宣言と初期化子は、修飾子と直前の Javadoc ごと。
  - import とアノテーションは、その記述（行にほかに何もなければ行ごと）。
  - 式は、文そのものなら文を消し、呼び出しや `new` の引数ならカンマごと消す。
- `insertBefore(code)` / `insertAfter(code)` は、文、メンバーや型の宣言、import の前後に、同じインデントの新しい行として入れる。
  宣言の前に入れるときは、直前の Javadoc などの前。式、パラメーター、アノテーションなどには使えない。
- `Block.insertAtStart(code)` / `insertAtEnd(code)` は、ブロックの先頭・末尾に文を入れる。メソッドの本体でなくてもよい。
- `MethodCall` には `rename`、`addArgument`、`removeArgument`（`ObjectCreation`、`ConstructorCall` は `rename` 以外）、
  `MethodDecl` には `rename`、`addParameter`、`removeParameter`、`insertAtStart`、`insertAtEnd`、`replaceBody`（`ConstructorDecl` は `rename` 以外）もある。
  既存の `CallEdit` / `MethodEdit` に回すので、既存の API からの編集と混ぜて使える。

入れ子になった同じ呼び出しを 1 回の繰り返しで置き換えると、外側だけが置き換わる（`wrap(wrap(a))` は `wrap(a)`）。
すべて取り除くには、結果を `JavaSource.parse(src.text())` で読み直して、残っている間繰り返す。

壊れたコードになる操作は、`UnsupportedOperationException` で止める。

- 波かっこなしの本体（`if (x) foo();` の `foo();`）と、`case A ->` の右側の文の前後への挿入。
- `case A ->` の右側の文の `remove()`（`switch` 文なら `{}` にするが、`switch` 式なら止める）。
- 文として書かれていない `Block`（メソッドや初期化子、`try` / `catch` / `finally`、ラムダ式の本体など）の `remove()` と前後への挿入。
- 文そのものである式を、文にできない式に `replaceWith` する（`wrap(a);` を `a` に）。
  `for` の初期化・更新の式と、ラムダ式の本体の式（`v -> wrap(v)` の `wrap(v)`）も同じで、`replaceWith` できるのは
  文にできる式（呼び出し、`new`、代入、`++` / `--`）だけ。値を返すラムダ式だとわかっているなら、`c.replace(arg.text())` と書く。
- 消せない種類の `remove()`（`int v = calc();` の `calc()` など）。
- ほかのアノテーションの要素の値になっているアノテーションの `remove()`（`@A(@B)`、`@A({@B, @C})`、`@A(x = @B)` の `@B`）。

### 既存の API と行き来する

- `node.ast()` は、そのノード自身か、それを含むいちばん内側の構文のクラス。
  `findAll(JavaParser.MethodCallContext.class)` で取ったノードなら、その `MethodCall`。
- `call.ast()` は `MethodCall`、`ConstructorCall`、`ObjectCreation` のどれか。`method.ast()` は `MethodDecl` か `ConstructorDecl`、`field.ast()` は `FieldDecl`。
- 逆向きは `edit()`（`CallEdit`、`MethodEdit`、`FieldEdit`）。既存の編集対象がない珍しい形（`<T>this(...)`、record の短い形のコンストラクタ）では null で、
  そのときは種類ごとの編集（`addArgument`、`addParameter` など）は `UnsupportedOperationException`。文法の木へは `node()`。
- 型の解決には、そのまま渡せる（`r.target(call)`、`r.typeOf(expression)`、`r.receiverType(call)`、`r.reason(call)`、`r.signature(method)`）。

```java
Resolution r = new TypeResolver(db).resolve(src);
for (MethodCall c : src.find(MethodCall.class, x -> x.name().equals("calc"))) {
    ResolvedMethod m = r.target(c);               // 解決できなければ null
    if (m != null && m.owner().equals("com.example.Foo")) {
        c.rename("compute");
    }
}
```

### 構文の木で表せない所

文法の木にまとまったノードがない部品は、ノードではなく文字列や真偽値で返す。

| 書き方 | ノードがないもの | 返し方 |
|---|---|---|
| `A.super.foo()`、`A.super.x` | `A.super` | `receiver()` は `A` で、`isQualifiedSuper()` が true |
| `outer.new D()` | 型の記述 | `type()` は null で、`typeName()` が `D` |
| `x instanceof String s` | 型（`String s` が 1 つの型として読まれる） | `type()` は null で、`pattern()` が `MatchPattern` を返す（その `type()` も null） |
| 古い形の `case String s:` | パターン | `labels()` に `Type` が入り、変数名は `variableName()` |
| `case null, default` | `null` | `labels()` には入らず、`hasNull()` と `isDefault()` が true |
| `Foo this` の形の仮引数（レシーバの宣言） | | `parameters()` に含めない |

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

## 型の解決（`jedit.symbols` / `jedit.resolve`）

呼び出しがどのクラスのどのメソッドを指すか、戻り値の型は何かを調べて、書き換えの条件に使える。
最初に JDK、ライブラリ（jar）、プロジェクトのソースの宣言を SQLite のシンボル表に登録し、それを参照して解決する。
登録のしかたは [docs/symbol.md](docs/symbol.md) に詳しく書いてある。

```java
try (SymbolDb db = SymbolDb.open(Paths.get("symbols.db"))) {
    db.indexJdk();                                             // 動かしている JDK（同じ版なら 2 回目以降は何もしない）
    db.indexJars(Arrays.asList(Paths.get("libs/foo.jar")));            // 依存する jar はまとめて渡す
    db.indexSources(Arrays.asList(Paths.get("src/main/java")));        // ソースのフォルダーもまとめて渡す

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

- `r.target(call)` は呼び出し先の宣言を返す（`owner()`、`name()`、`parameterTypes()`、`returnType()`、`origin()` = JDK / JAR / SOURCE）。`new` ならコンストラクタ。
- `r.typeOf(call)` は式の型。型引数を当てはめたあとの型になる（`list.get(0)` なら `java.lang.String` など）。
- ほかに `r.receiverType(call)`、`r.signature(methodEdit)`、`r.reason(call)`（解決できなかった理由）、`r.unresolved()` がある。
- 型は `java.util.Map<java.lang.String, java.util.List<java.lang.Integer>>` の形の文字列。入れ子の型は `java.util.Map.Entry`。

### 制限

- 解決できないときは null（不明）を返し、推測では埋めない。型の一部だけ不明なら、その部分が `?` になる（`new ArrayList<>()` は `java.util.ArrayList<?>`）。
- ラムダ式の仮引数の型は解決しない（`list.forEach(x -> x.foo())` の `x.foo()` は不明。`forEach` 自体は解決できる）。
- 代入先や渡す先の型からの推論はしない。そこに左右される型引数は `?` になる（`List<Object> a = Arrays.asList("x")` の右辺は `java.util.List<?>`）。
- jar を渡していないライブラリのクラスを継承しているクラスでは、継承した可能性のあるメンバーを解決しない（自分で宣言していて型が完全に一致するものだけ解決する）。
- Lombok などが生成するメンバー、ローカルクラス・無名クラスが自分で宣言したメンバーは扱わない。
- jar を入れ替えたら、シンボル表を作り直す（ソース側に書いた型名の解決が古いまま残るため）。ソースは 1 つでも変わると、渡したもの全部を読み直す。

### コマンド

```powershell
./gradlew index --args="symbols.db --jdk --jar C:/path/to/libs --src C:/path/to/src"   # シンボル表を作る（--jar はフォルダーなら中の jar すべて）
./gradlew index --args="symbols.db --show java.util.List#get"                          # シンボル表の中身を見る
./gradlew resolve --args="symbols.db C:/path/to/src"                                   # 解決できた割合と、できなかった理由
./gradlew resolve --args="symbols.db --calls C:/path/to/App.java"                      # 呼び出し 1 つごとの結果（--unresolved なら不明のものだけ）
./gradlew javacCheck --args="symbols.db --cp C:/path/to/libs C:/path/to/src"           # このライブラリの解決結果を javac の結果と比較する（テスト用）
```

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

## ビルドと実行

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

### コマンドラインのツール

引数は `--args="..."` にまとめて渡す。相対パスは、このフォルダー（ルート）から見たものになる。
パスの区切りは `/` で書く（`\` は引用符の中でエスケープとして扱われることがある）。

| コマンド | 内容 |
|---|---|
| `./gradlew demo` | `samples/Calc.java` を書き換えて表示 |
| `./gradlew tryFiles --args="C:/path/to/project"` | 実ファイルで解析と書き換えを試す（ファイルは変更しない） |
| `./gradlew index --args="..."`、`resolve`、`javacCheck` | 型の解決（上の「型の解決」の節） |
| `./gradlew review --args="..."` | 手動マージの結果を調べる（[docs/jmerge.md](docs/jmerge.md)） |

Gradle を通さずに直接起動することもできる。何度も実行するときは、こちらのほうが速い。

```powershell
java -cp "build/libs/jedit-1.0.jar;lib/*" jedit.demo.TryFiles C:\path\to\project
```

`tryFiles` はフォルダー、`.java`、`.zip` を受け取り、ファイルごとに次の 4 つを順に確かめて件数を表示する。
解析できるか。何も変更せずに文字列へ戻したとき、元と 1 文字も違わないか。
引数の追加・削除、改名、文の挿入、メソッド削除ができるか。書き換えた結果をもう一度解析できるか。

### JDK 8 で使うときの注意

- ANTLR は 4.9.3 を使っている。生成ツールまで Java 8 で動く最後の版（4.10 以降は Java 11 以上が必要）。
- パーサは生成済みのもの（`src/generated/java`）を置いてあるので、普段のビルドでは生成しない。
  文法を変えたときだけ `./gradlew generateParser` を実行する（Java 8 でも動く）。
- 型の解決（`db.indexJdk()`、`db.indexJars()`）と `JavacCheck` は javac を使うので、JRE ではなく JDK が要る。
  JDK 8 では `lib/rt.jar` のクラスを、Java 9 以降ではモジュールのクラスをシンボル表に登録する。
- 値を持つだけのクラス（Java 16 以降なら record で書くもの）は、Lombok の `@lombok.Value` で書いてある。
  `lombok.config` でアクセサを `name()` の形にしている（`getName()` ではない）。Lombok はコンパイルのときだけ使い、
  できた jar には入らない。IDE で開くときは、IDE の Lombok 対応を有効にする。
- Java 9 以降の API（`List.of`、`String.strip`、`Files.readString` など）の代わりは `jedit.Compat` にまとめてある。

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
| `lib/` | ANTLR、sqlite-jdbc、slf4j、java-diff-utils、Lombok（コンパイル用） |
| `samples/`、`src/main/java/jedit/demo/` | サンプル |
