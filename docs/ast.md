# 構文をクラスで扱う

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
    Expression r = c.yobidashiMoto();             // a.a.wrap(x) なら a.a。なければ null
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
[superpowers/specs/2026-12-15-ast-classes-design.md](superpowers/specs/2026-12-15-ast-classes-design.md) の「クラスの一覧」にある。

説明が「内部用。」で始まるメソッドやクラス（`AstExpressions`、`JavaSource.astTree()` など）は、
パッケージをまたいでライブラリの中で使うために公開しているもので、利用者が呼ぶものではない。

## 探す

- `src.ast()` はファイル全体の `CompilationUnit`。`src.find(クラス)` と `find(クラス, 条件)` は `src.ast().find(...)` と同じ。
  `Expression.class` や `Statement.class` のような親のクラスも渡せる。
- どのクラスにも `find`（自分自身は含まない）、`parent()`、`children()`、`kakomu(クラス)`（いちばん近い祖先）、
  `text()`（元の記述）、`line()`（行番号）、`node()`（指すノードの `Node`）がある。
- `find` は出てくる順に返す。同じ位置から始まるものは外側が先（`a.b().c()` なら `c` の呼び出しが先、`b` の呼び出しが後）。
- 同じ構文には、常に同じオブジェクトを返す。読み取りは、部品があればそのクラス、なければ null。並びは `List`（なければ空）。

## 書き換える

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

## 既存の API と行き来する

- `node.ast()` は、そのノード自身か、それを含むいちばん内側の構文のクラス。
  `findAll(JavaParser.MethodCallContext.class)` で取ったノードなら、その `MethodCall`。
- `call.ast()` は `MethodCall`、`ConstructorCall`、`ObjectCreation` のどれか。`method.ast()` は `MethodDecl` か `ConstructorDecl`、`field.ast()` は `FieldDecl`。
- 逆向きは `edit()`（`CallEdit`、`MethodEdit`、`FieldEdit`）。既存の編集対象がない珍しい形（`<T>this(...)`、record の短い形のコンストラクタ）では null で、
  そのときは種類ごとの編集（`addArgument`、`addParameter` など）は `UnsupportedOperationException`。文法の木へは `node()`。
- 型の解決には、そのまま渡せる（`r.target(call)`、`r.typeOf(expression)`、`r.yobidashiMotoType(call)`、`r.reason(call)`、`r.signature(method)`）。

```java
Resolution r = new TypeResolver(db).resolve(src);
for (MethodCall c : src.find(MethodCall.class, x -> x.name().equals("calc"))) {
    ResolvedMethod m = r.target(c);               // 解決できなければ null
    if (m != null && m.owner().equals("com.example.Foo")) {
        c.rename("compute");
    }
}
```

## 構文の木で表せない所

文法の木にまとまったノードがない部品は、ノードではなく文字列や真偽値で返す。

| 書き方 | ノードがないもの | 返し方 |
|---|---|---|
| `A.super.foo()`、`A.super.x` | `A.super` | `yobidashiMoto()` は `A` で、`isQualifiedSuper()` が true |
| `outer.new D()` | 型の記述 | `type()` は null で、`typeName()` が `D` |
| `x instanceof String s` | 型（`String s` が 1 つの型として読まれる） | `type()` は null で、`pattern()` が `MatchPattern` を返す（その `type()` も null） |
| 古い形の `case String s:` | パターン | `labels()` に `Type` が入り、変数名は `variableName()` |
| `case null, default` | `null` | `labels()` には入らず、`hasNull()` と `isDefault()` が true |
| `Foo this` の形の仮引数（レシーバの宣言） | | `parameters()` に含めない |
