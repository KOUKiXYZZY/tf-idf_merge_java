# 構文をクラスで扱う API（AST クラス）設計メモ

> **2026-12-22 追記**: パッケージの分け方と公開範囲の決まりは、
> [構文のクラスをパッケージに分ける設計メモ](2026-12-22-ast-packages-design.md) で変えた。
> このメモの「すべてパッケージ `jedit` に置く」「コンストラクタはパッケージ内だけ」は、そちらに置き換わっている。
> 「公開メソッドの引数や戻り値に文法の型を出さない」の決まりは、Javadoc が「内部用。」で始まるメンバーには当てはめない
> （パッケージをまたいでライブラリの中で使うために `public` にしたもの）。
> ほかの内容（クラスの一覧、読み取りと書き換えの決まり）はそのまま。

## 目的

`jedit` で見つけたものを、`MethodCall` や `If` のような意味のあるクラスで扱えるようにする。

今は、探した結果がすべて `Node` で、種類は ANTLR の文法の型（`JavaParser.MethodCallContext` など）で指定する。
そのため、文法の木の形を知らないと書けない場面が多く、使いにくい。実際に出てきた例:

- メソッド呼び出しの名前を取るのに、`(JavaParser.MethodCallContext) n.context()` へのキャストと `identifier()` の null 確認が要る。
- `MethodCallContext` と `MethodCallExpressionContext` を取り違えると、`obj.bar()` の形が拾えない。
- レシーバは `n.parent().children().get(0)`。`a.a.bar()` を分けるのも子の位置で指定する。
- 呼び出しが文そのものかどうかは、`StatementContext` の `statementExpression` を見ないと分からない。
- 呼び出しを置き換える相手は `n` ではなく `n.parent()`（`n` だと `obj.wrap(a)` が `obj.a` になる）。
- メソッド宣言のノードは修飾子を含まないので、`remove()` すると修飾子が残って次のメソッドに付く。

これらを、文法の木を知らなくても書けるようにする。

```java
for (MethodCall c : src.find(MethodCall.class)) {     // クラスで探す。キャストなし
    c.name();                              // bar
    Expression r = c.receiver();           // a.a.bar() なら FieldAccess（a.a）。なければ null
    c.arguments();                         // List<Expression>
    c.rename("qux");                       // 名前だけ変える
    c.replaceWith(c.arguments().get(0));   // レシーバごと第一引数に置き換える。かっこは必要なら付く
    c.statement();                         // 呼び出しが文そのものならその文。式の途中なら null
}
for (If s : method.find(If.class)) {
    s.condition();                         // Expression
    s.thenBranch();                        // Statement
    s.elseBranch();                        // Statement。なければ null
    s.remove();
}
```

## 決まっていること

依頼した人（こうきくん）が決めたこと:

- 構文をクラスで抽象化する。今の形は使いにくい。
- **範囲は全部**。使う所だけでなく、式・文・宣言のすべての種類をクラスにする（検討時の B 案）。
- **今の木にクラスをかぶせる**。読むのはクラスで、書き換えは今までどおり文字列で指示する（下の「作り方」の案 1）。

それ以外は、このメモを書いた側の判断。「判断」と書いた所は、依頼した人が直してよい。

## やること

- 式・文・宣言・型などの構文 1 種類ごとに、読み取り用のメソッドを持つクラスを用意する（一覧は後ろ）。
- クラスで探す（`find`）、親子をたどる（`parent` / `children` / `enclosing`）、部品を取る（`receiver()`、`condition()` など）。
  どれも、返すものは最初からそのクラスになっている。
- 既にある編集（置き換え、削除、前後への挿入、改名、引数・仮引数の追加と削除、本体の先頭・末尾への挿入）を、新しいクラスから呼べるようにする。
- 既存の API（`Node`、`CallEdit`、`MethodEdit`、`FieldEdit`、`findAll`、`calls()` など）と行き来できるようにする。
- 型の解決（`Resolution`）に、新しいクラスをそのまま渡せるようにする。

## やらないこと

- **部品を組み立てて書き換えること**（`new MethodCall(...)`、`setName(...)`、木からコードを出力する仕組み）。検討時の案 2。
- visitor（`accept(Visitor)`）。`find`、`children()`、`instanceof` で足りる（判断）。
- `module-info.java` の中身（`module`、`requires` など）のクラス。
- コメントと Javadoc をノードにすること。
- **新しい種類の編集**（修飾子の追加・削除、import の追加、文の並べ替えなど）。例外は後ろの「書き換え」に書いた 3 つだけ。
- 既存の API の削除・改名・非推奨の印。
- 意味の区別。`a.b` がフィールドの参照か、パッケージとクラスの名前かは、構文だけでは分からないので区別しない（どちらも `FieldAccess`）。

## やってはいけないこと

- 既存の公開メソッドの動きが変わること。既存のテスト（`EditTests`、`ResolveTests`、`MergeTests`）を書き換えないと通らなくなること。
- 触っていない所の記述（空白、改行、コメント）が変わること。
- 新しいクラスの公開メソッドの引数や戻り値に、文法の型（`JavaParser.XxxContext`）が出ること。逃げ道の `node()` だけは別。
- **黙って壊れたコードを出すこと**。たとえば式を消して `;` だけ残る、波かっこなしの本体の前に文を入れて意味が変わる、など。
  その操作ができない場面では `UnsupportedOperationException` にする。
- 式・文・宣言のどれかに、クラスのない種類が残ること。

## 制約

- ソースは Java 8 の文法と API だけで書く（既存の `Compat` を使う）。依存する jar は増やさない。
- 文法（`grammar/*.g4`）と生成されたパーサ（`src/generated`）は変えない。
- テストは既存と同じ形（`main` を持つクラス、`eq(名前, 期待, 実際)`）。`AstTests` を足し、`gradlew build` で実行されるようにする。
- コメントと文書は日本語、テストの名前は英語（既存に合わせる）。

## 作り方

検討した案:

1. **今の木にクラスをかぶせる。採用。** クラスは文法の木のノードを 1 つ指し、読み取りはそこから計算する。
   書き換えは今の仕組み（編集を記録し、`text()` でトークン列に差分を当てる）をそのまま使う。
   元の記述が保たれ、種類ごとに段階的に足せる。
2. 別の木を組み立てて、部品で書き換える（JavaParser ライブラリの形）。文字列を書かずに済むが、
   全クラスに組み立て用の口と、木からコードを出力する仕組みが要る。作業は案 1 の 2〜3 倍。
   変えた所の書式は出力の仕組みが決めることになり、「元の記述のまま」を保ちにくい。
3. JavaParser ライブラリに乗り換える。以前の設計（ノード API）で見送った理由が今も当てはまる。
   型の解決と `jmerge` も今の木の上に作ってあるので、作り直しになる。
4. 文法からクラスを自動で作る。できるクラスが文法の形のままで、使いにくさが残る。

依頼した人が案 1 を選んだ。

## 全体の形

### 新しいクラスは `Node` とは別の階層にする（判断）

すべての新しいクラスの親を `AstNode` とし、`Node` は継承しない。`AstNode` は中に `Node` を 1 つ持ち、編集はそこへ回す。

理由: `Node` を継承すると、`parent()`、`children()`、`findAll(文法の型)`、`ancestor(文法の型)`、`enclosingMethod()` など、
文法の木を前提にしたメソッドが新しいクラスにも並んでしまう。別の階層にすれば、新しいクラスのメソッドは
構文の言葉だけになり、`parent()` を「構文としての親」の意味で使える。既存の `Node` は 1 行も変えずに済む。

`text()`、`line()`、`replace(code)`、`remove()`、`insertBefore(code)`、`insertAfter(code)` は、`Node` と同じ名前で `AstNode` にもある。

パッケージは `jedit` のまま（判断）。`Rewriter`、`CommaList`、`Declarations` などパッケージの中だけの部品を使うため。

### どの文法ノードを指すか

`AstNode` は文法の木のノードを 1 つ指す（以下「指すノード」）。`text()` と編集の範囲は、指すノードの範囲になる。
選び方の決まり:

- **その構文の全体を含む、いちばん外側のノード**を指す。
  - メソッド呼び出しはレシーバを含む（`obj.bar(2)` の全体）。だから `replace` がレシーバごと置き換わる。
  - 宣言は修飾子とアノテーションを含む（`public static void f() { }` の全体）。だから `remove` で修飾子が残らない。
  - 式だけの文やローカル変数の宣言は、末尾の `;` を含む。
- 包むだけのノード（引数の並び、かっこ、`blockStatement`、`classBody` など）は `AstNode` にならない。
- 同じ構文には、常に同じオブジェクトを返す。

### 入口と、探す・たどる

```java
CompilationUnit unit = src.ast();                    // ファイル全体
List<MethodCall> calls = src.find(MethodCall.class); // src.ast().find(...) と同じ
```

`JavaSource` に `ast()`、`find(kind)`、`find(kind, 条件)` を足す。`AstNode` には次がある。

| メソッド | 内容 |
|---|---|
| `find(Class<T> kind)` | 子孫のうち kind のものを、出てくる順に（自分自身は含まない）。`Expression.class` のような親のクラスも渡せる |
| `find(Class<T> kind, Predicate<T> 条件)` | そのうち条件に合うもの |
| `parent()` | 構文としての親（いちばん近い外側の `AstNode`）。`CompilationUnit` なら null |
| `children()` | 構文としての子（直接の内側の `AstNode`）を、出てくる順に |
| `enclosing(Class<T> kind)` | いちばん近い祖先のうち kind のもの。なければ null。`c.enclosing(MethodDecl.class)` など |
| `text()` / `line()` | 元の記述（空白とコメントを含む）と、行番号（1 始まり） |
| `node()` | 指すノードの `Node`。文法の木に下りる逃げ道 |

`find` という名前にしたのは、既存の `findAll(Class<? extends ParserRuleContext>)` と引数の型が
コンパイル後に同じになり、同じ名前では足せないため。

### 書き換え

編集は記録するだけで、`src.text()` でまとめて適用する（今までと同じ）。新しいコードは文字列で渡す。

どのクラスにもあるもの:

- `replace(String code)` — この構文の記述を code に置き換える（`Node.replace` と同じ決まり）。
- `replaceWith(AstNode other)` — other の元の記述で置き換える。**新しい編集その 1。**
  式を式で置き換えるとき、意味が変わるならかっこで囲む。`wrap(a + b) * 2` の `wrap(a + b)` を `a + b` に置き換えると `(a + b) * 2`。
  引数、添字、かっこの中、条件、初期値の位置では囲まない（`use(wrap(a + b))` は `use(a + b)`）。
  余分なかっこが付くのは構わないが、足りなくて意味が変わるのは不可。
- `remove()` — 下の表のとおり。表にない種類は `UnsupportedOperationException`。
- `insertBefore(String code)` / `insertAfter(String code)` — 文、メンバーや型の宣言、import で使える。同じインデントの新しい行として入れる。
  それ以外の種類では `UnsupportedOperationException`。
  - 文は、文が並ぶ所（ブロックの直下、`case A:` の形の `case` の直下）にあるときだけ。
  - 宣言の `insertBefore` は、その宣言の「直前に続くコメント」（Javadoc など）の前に入れる。Javadoc と宣言の間には入れない。
    境目は、既存の `declaration()` と同じ決め方（空行で離れたコメントは含めない。`detachComments` に従う）。

`remove()` ができる種類:

| 種類 | 消し方 |
|---|---|
| 文（`Statement`） | 今の `Node.remove()` と同じ。行ごと消す。`else` の後ろなら `else` も消す。波かっこなしの本体なら `{}` にする |
| `MethodDecl`、`ConstructorDecl`、`FieldDecl` | 今の `MethodEdit.remove()` / `FieldEdit.remove()` と同じ。修飾子と直前の Javadoc ごと消す |
| 型の宣言（`TypeDecl`）、`Initializer` | 上と同じ消し方（修飾子と直前の Javadoc ごと） |
| `ImportDecl`、`Annotation` | その記述を消す。行にほかに何もなければ行ごと |
| 式（`Expression`） | **新しい編集その 2。** 式が文そのもの（`foo();` の `foo()`）なら、その文を消す（文の決まりに従う）。呼び出しや `new` の引数なら、カンマごと消す。それ以外（`int v = calc();` の `calc()` など）は `UnsupportedOperationException` |

### 止める場面（判断）

出力の検査は「構文として読めるか」だけで、この文法は Java として正しくない形もいくつか受け入れる。
そのため、次の場面は構文エラーにならずに壊れる。構造から機械的に見分けられるので、`UnsupportedOperationException` で止める。

| 場面 | 例 | 扱い |
|---|---|---|
| 波かっこなしの本体の前後への挿入 | `if (x) foo();` の `foo();` | 例外 |
| `case A ->` の右側の文の前後への挿入 | `case 1 -> foo();` の `foo();` | 例外 |
| `case A ->` の右側の文の `remove()` | 同上 | `switch` 文なら `{}` にする（`case 1 -> {}`）。`switch` 式なら値がなくなるので例外 |
| 文として書かれていない `Block` の `remove()` と前後への挿入 | メソッドや初期化子の本体、`try` / `catch` / `finally` の本体、ラムダ式の本体、`case A ->` の右側のブロック | 例外（`static { }` の本体を消すと `static` が次のフィールドに付く、など） |
| 文そのものである式の `replaceWith` で、置き換える式が文にできない種類 | `wrap(a);` を `a` に（`a;` は Java の文ではない） | 例外。文にできるのは、呼び出し、`new`、代入、`++` / `--` |
| 上の表にない種類の `remove()`、式の `remove()` で決まりに合わないもの | `int v = calc();` の `calc()` | 例外 |

`switch` 式の `case 1 -> foo();` の `foo()` は、Java では値だが、この文法では式だけの文になる。
木のとおり `ExpressionStatement` として扱い（`statement()` も返す）、編集は上の表の決まりで止める。

`replace(String code)` に渡された文字列の中身は調べない（構文として読めるかだけを確かめる。今までと同じ）。

実装していて同じ種類の場面がほかに見つかったら、同じ考え方で止める。止めるか迷ったら止める。

種類ごとの編集（既存の編集対象に回す）:

| クラス | メソッド | 回す先 |
|---|---|---|
| `MethodCall` | `rename`、`addArgument(code)`、`addArgument(index, code)`、`removeArgument(index)` | `CallEdit` |
| `ObjectCreation`、`ConstructorCall` | `addArgument`、`removeArgument` | `CallEdit` |
| `MethodDecl` | `rename`、`addParameter`、`removeParameter`、`insertAtStart`、`insertAtEnd`、`replaceBody` | `MethodEdit` |
| `ConstructorDecl` | 上から `rename` を除いたもの | `MethodEdit` |
| `Block` | `insertAtStart(code)`、`insertAtEnd(code)` | **新しい編集その 3。** メソッドの本体なら `MethodEdit` に回す。それ以外のブロックでも同じ書式で入れる |

編集どうしの決まりは今のまま（外側の置き換えが優先、`replace` と `remove` なら `remove` が優先、結果が構文エラーなら `RewriteException`）。
新しいクラスからの編集も、既存の API からの編集も、同じ場所に記録されるので混ぜて使える。

## クラスの一覧

名前の付け方: 式と文は構文の名前そのまま（`MethodCall`、`If`）。宣言は `Decl` を付ける（`MethodDecl`）。
JDK のよく使うクラスと重なる名前は避ける（`Class`、`Enum`、`Package`、`Pattern` は使わない）。

読み取りのメソッドは、部品があればそのクラスを、なければ null を返す。並びは `List`（なければ空）を返す。

### 共通

| クラス | 構文 | 読み取り |
|---|---|---|
| `AstNode` | すべての親（抽象） | 上の表のとおり |
| `CompilationUnit` | ファイル全体 | `packageDecl()`、`imports()`、`types()` |
| `PackageDecl` | `package a.b;` | `name()`、`annotations()` |
| `ImportDecl` | `import static a.B.*;` | `name()`（`a.B`）、`isStatic()`、`isOnDemand()`（`.*` 付き） |
| `Type` | 型の記述。`int`、`List<String>[]`、`void`、`? extends T` | `name()`（型引数と `[]` を除いた名前）、`typeArguments()`、`arrayDimensions()`、`isPrimitive()`、`isVoid()`、`isWildcard()`、`bounds()`、`annotations()` |
| `TypeParameter` | `<T extends A & B>` の `T extends A & B` | `name()`、`bounds()` |
| `Annotation` | `@A`、`@A(1)`、`@A(x = 1)` | `name()`、`names()`（要素の名前）、`value()`（名前なしの値）、`value(name)` |
| `Parameter` | 仮引数、record の要素、ラムダ式の引数 | `name()`、`type()`（型を書いていなければ null）、`isVarArgs()`、`isFinal()`、`annotations()` |
| `Variable` | 宣言される変数 1 つ（`int a = 1, b;` の `a = 1` と `b`） | `name()`、`type()`（`var` なら null）、`arrayDimensions()`（名前の後ろの `[]`）、`initializer()` |

`Type` は 1 クラスにまとめる（判断）。クラス型・基本型・配列・ワイルドカードを分けない。

### 宣言

修飾子を持つものは `Decl`（抽象）を親にする。`Decl` の読み取り: `modifiers()`（`public` などのキーワードを書かれた順に。アノテーションは含まない）、
`annotations()`、`hasModifier(String)`、`isPublic()`、`isProtected()`、`isPrivate()`、`isStatic()`、`isAbstract()`、`isFinal()`。

| クラス | 構文 | 読み取り（`Decl` のものに加えて） |
|---|---|---|
| `TypeDecl` | 型の宣言の親（抽象） | `name()`、`typeParameters()`、`members()`、`methods()`、`constructors()`、`fields()`、`types()`（入れ子の型） |
| `ClassDecl` | `class` | `superclass()`、`interfaces()`、`permits()` |
| `InterfaceDecl` | `interface` | `extendsTypes()`、`permits()` |
| `EnumDecl` | `enum` | `interfaces()`、`constants()` |
| `RecordDecl` | `record` | `components()`（`Parameter`）、`interfaces()` |
| `AnnotationDecl` | `@interface` | （`members()` に `AnnotationMember` が入る） |
| `MethodDecl` | メソッド（インターフェースのものを含む） | `name()`、`returnType()`（`void` も `Type`）、`typeParameters()`、`parameters()`、`thrown()`、`body()`（なければ null）、`edit()` |
| `ConstructorDecl` | コンストラクタ（record の短い形を含む） | `name()`、`typeParameters()`、`parameters()`、`thrown()`、`body()`、`isCompact()`、`edit()` |
| `FieldDecl` | フィールド（インターフェースの定数を含む）。`int a, b;` は 1 つ | `type()`、`variables()`、`names()`、`edit()` |
| `Initializer` | `static { }` と `{ }` | `isStatic()`、`body()` |
| `EnumConstant` | enum の定数 | `name()`、`arguments()`、`members()`（本体の中）、`annotations()` |
| `AnnotationMember` | `@interface` の中の `String value() default "";` | `name()`、`type()`、`defaultValue()` |

`edit()` は既存の編集対象（`MethodEdit` / `FieldEdit`）を返す。`declaration()`、`signature()`、`classPath()`、`copy` など、
既存の機能を使うときの橋渡し。

### 文

`Statement`（抽象）を親にする。

| クラス | 構文 | 読み取り |
|---|---|---|
| `Block` | `{ ... }`（メソッドの本体、`try` の本体なども含む） | `statements()` |
| `LocalVariable` | `final int a = 1, b;` | `type()`（`var` なら null）、`variables()`、`isFinal()`、`annotations()` |
| `LocalTypeStatement` | メソッドの中で宣言したクラスなど | `declaration()`（`TypeDecl`） |
| `ExpressionStatement` | `foo();`、`i++;`、`x = 1;` | `expression()` |
| `If` | `if` | `condition()`、`thenBranch()`、`elseBranch()` |
| `For` | `for (初期化; 条件; 更新)` | `init()`（`Expression` か `Variable` の並び）、`condition()`、`update()`、`body()` |
| `ForEach` | `for (T x : xs)` | `variableName()`、`variableType()`（`var` なら null）、`iterable()`、`body()` |
| `While` | `while` | `condition()`、`body()` |
| `DoWhile` | `do { } while (...)` | `body()`、`condition()` |
| `Try` | `try` | `resources()`、`block()`、`catches()`、`finallyBlock()` |
| `Switch` | `switch` 文（`case A:` の形も `case A ->` の形も） | `selector()`、`cases()` |
| `Synchronized` | `synchronized (x) { }` | `lock()`、`body()` |
| `Return` / `Throw` / `Yield` | `return x;` / `throw x;` / `yield x;` | `value()`（`return;` なら null） |
| `Break` / `Continue` | `break label;` / `continue label;` | `label()`（なければ null） |
| `Assert` | `assert a : b;` | `condition()`、`message()` |
| `Labeled` | `label: 文` | `label()`、`statement()` |
| `Empty` | `;` だけの文 | — |

文の部品（`Statement` ではなく `AstNode`）:

| クラス | 構文 | 読み取り |
|---|---|---|
| `CatchClause` | `catch (A \| B e) { }` | `parameterName()`、`exceptionTypes()`、`body()` |
| `Resource` | `try (...)` の中の 1 つ | `name()`、`type()`、`initializer()`（名前だけなら null） |
| `SwitchCase` | `case` 1 つ分（`switch` 式のものも） | `labels()`（`default` なら空）、`isDefault()`、`hasNull()`、`variableName()`、`isArrow()`、`guard()`、`statements()` |

### 式

`Expression`（抽象）を親にする。`Expression` の読み取り: `statement()`（この式が文そのものなら、その `ExpressionStatement`。違えば null）。

| クラス | 構文 | 読み取り |
|---|---|---|
| `MethodCall` | `foo(1)`、`obj.foo(1)`、`obj.<T>foo(1)`、`super.foo()` | `name()`、`receiver()`、`arguments()`、`typeArguments()`、`edit()` |
| `ConstructorCall` | `this(...)`、`super(...)` | `isThis()`、`isSuper()`、`arguments()`、`edit()` |
| `ObjectCreation` | `new C(1)`、`new C() { ... }`、`outer.new D()` | `typeName()`（`C`）、`type()`、`arguments()`、`outer()`、`hasBody()`、`members()`、`edit()` |
| `ArrayCreation` | `new int[3][]`、`new int[] {1, 2}` | `elementType()`、`dimensions()`（大きさを書いた式）、`dimensionCount()`、`initializer()` |
| `ArrayInitializer` | `{1, 2}`（配列の初期値、アノテーションの値） | `elements()` |
| `Name` | 名前 1 つ（`x`） | `name()` |
| `FieldAccess` | `a.b` | `scope()`（`a`）、`name()`（`b`） |
| `This` / `Super` | `this`、`Outer.this` / `super` | `This` に `qualifier()`（`Outer`。なければ null） |
| `Literal` | `1`、`"s"`、`true`、`null` | `kind()`（INT、FLOAT、CHAR、STRING、TEXT_BLOCK、BOOLEAN、NULL） |
| `ClassLiteral` | `String.class` | `type()` |
| `Parenthesized` | `(式)` | `inner()` |
| `ArrayAccess` | `a[i]` | `array()`、`index()` |
| `Unary` | `-a`、`!a`、`++i`、`i++` | `operator()`、`operand()`、`isPostfix()` |
| `Binary` | `a + b`、`a && b`、`a << b` | `left()`、`operator()`、`right()` |
| `Assignment` | `a = b`、`a += b` | `target()`、`operator()`、`value()` |
| `InstanceOf` | `a instanceof T`、`a instanceof T t` | `expression()`、`type()`（変数のない形のとき）、`pattern()`（変数や分解のある形のとき） |
| `Conditional` | `a ? b : c` | `condition()`、`thenExpression()`、`elseExpression()` |
| `Cast` | `(T) a` | `type()`、`types()`（`(A & B) a` のとき）、`expression()` |
| `Lambda` | `x -> x + 1`、`(a, b) -> { }` | `parameters()`、`body()`（`Expression` か `Block`） |
| `MethodReference` | `a::b`、`T::new` | `scope()`（`Expression` か `Type`）、`name()`（`T::new` なら `new`）、`typeArguments()` |
| `SwitchExpression` | 式として使う `switch` | `selector()`、`cases()` |

式の部品: `MatchPattern`（`instanceof` と `case` のパターン。`typeName()`、`type()`、`variableName()`、`components()`）。

### 文法との対応

式（文法の `expression` の 14 種類）は、次のように必ずどれかのクラスになる。

| 文法 | クラス |
|---|---|
| `PrimaryExpression` | 中身で分ける: `(式)` → `Parenthesized`、`this` → `This`、`super` → `Super`、リテラル → `Literal`、名前 → `Name`、`T.class` → `ClassLiteral`、`<T>foo()` → `MethodCall`、`<T>this(...)` / `<T>super(...)` → `ConstructorCall` |
| `SquareBracketExpression` | `ArrayAccess` |
| `MemberReferenceExpression` | `.` の後ろで分ける: 名前 → `FieldAccess`、呼び出し → `MethodCall`（`this(...)` / `super(...)` なら `ConstructorCall`）、`this` → `This`、`new` → `ObjectCreation`、`super.名前(...)` → `MethodCall`、`super.名前` → `FieldAccess`、型引数つきの呼び出し → `MethodCall` |
| `MethodCallExpression` | `MethodCall`（`this(...)` / `super(...)` なら `ConstructorCall`） |
| `MethodReferenceExpression` | `MethodReference` |
| `ExpressionSwitch` | `SwitchExpression` |
| `PostIncrementDecrementOperatorExpression`、`UnaryOperatorExpression` | `Unary` |
| `CastExpression` | `Cast` |
| `ObjectCreationExpression` | `ObjectCreation`（配列なら `ArrayCreation`） |
| `BinaryOperatorExpression` | 演算子が `=`、`+=` などの代入なら `Assignment`、それ以外は `Binary` |
| `InstanceOfOperatorExpression` | `InstanceOf` |
| `TernaryExpression` | `Conditional` |
| `ExpressionLambda` | `Lambda` |

文（文法の `statement` の 19 種類）は `StatementContext` を指し、先頭のキーワードなどで分ける。
`for` は中身で `For` と `ForEach` に分ける。`switch` は古い形も、式の形を文として書いたものも `Switch`。
ブロックの直下のローカル変数の宣言とローカルの型は、`blockStatement` を指す（`;` を含めるため）。
`Block` は、文として書かれた所では `StatementContext` を、メソッドの本体などでは `block` を指す。

宣言は、修飾子を含む外側のノードを指す: トップレベルの型は `typeDeclaration`、クラスの中のメンバーは `classBodyDeclaration`、
インターフェースの中のメンバーは `interfaceBodyDeclaration`、`@interface` の中は `annotationTypeElementDeclaration`、
ローカルの型は `localTypeDeclaration`。`;` だけの空の宣言はクラスにしない。

`Variable` は `variableDeclarator`、インターフェースの定数の `constantDeclarator`、`var x = ...` の形のローカル変数の宣言を指す。
`Parameter` は `formalParameter`、`recordComponent`、ラムダ式の引数（型つき、`var` つき、名前だけ）を指す。
`Type` は `typeType` のほか、`void`、ワイルドカード、`throws` と `catch` の型の名前、`new` の後ろの型の名前を指す。

### 構文の木で表せない所（判断）

`AstNode` は必ず文法ノードを 1 つ指す。ノードの一部（トークンの範囲）だけを指す `AstNode` は作らない。
そのため、文法の木にまとまったノードがない部品は、ノードではなく文字列で返す。

- `A.super.foo()`: `A.super` をまとめたノードがない。`receiver()` は `A`（`Name`）を返し、`isQualifiedSuper()` が true になる。
  `A.super.x` の `FieldAccess` も同じ。
- `outer.new D()`: 型の記述をまとめたノードがないので、`type()` は null。`typeName()` は `D` を返す。
- `x instanceof String s`（修飾子のない、ふつうの形）: この文法では `String s` が 1 つの型のノードとして読まれ、型だけのノードがない
  （既存の `RawType` と `TypeResolver` も、この読まれ方を前提に避けている）。
  このノードは `Type` にせず、`MatchPattern` にする。`InstanceOf.type()` は null、`pattern()` がその `MatchPattern` を返す。
  `MatchPattern.typeName()` は `String`、`variableName()` は `s`、`type()` は null。`find(Type.class)` にも出ない。
  `x instanceof final String s` や `x instanceof Point(int a, int b)` は文法の `pattern` になるので、`type()` も取れる。
- 古い形の `case String s:`: 型と変数名が並ぶだけで、パターンのノードがない。`labels()` には `Type`（`String`）が入り、
  変数名は `SwitchCase.variableName()` で返す。
- `case null, default`: `null` のノードがない。`labels()` には入らず、`hasNull()` と `isDefault()` が true になる。
- メソッドの `Foo this` の形の仮引数（レシーバの宣言）: `parameters()` に含めない。

## 既存の API との行き来

| 足すもの | 内容 |
|---|---|
| `JavaSource.ast()`、`find(kind)`、`find(kind, 条件)` | 入口 |
| `AstNode.node()` | 指すノードの `Node` |
| `Node.ast()` | このノード自身か、これを含むいちばん内側の `AstNode`。`findAll(JavaParser.MethodCallContext.class)` で取ったノードなら、その `MethodCall` |
| `CallEdit.ast()`、`MethodEdit.ast()`、`FieldEdit.ast()` | 既存の編集対象から、対応する `MethodCall` / `ConstructorCall` / `ObjectCreation`、`MethodDecl` / `ConstructorDecl`、`FieldDecl` へ |
| `edit()`（`MethodCall`、`ConstructorCall`、`ObjectCreation`、`MethodDecl`、`ConstructorDecl`、`FieldDecl`） | 逆向き。既存の編集対象がない珍しい形（`<T>this(...)`、record の短いコンストラクタ）では null で、その種類ごとの編集は `UnsupportedOperationException` |
| `Resolution` | `target(MethodCall)`、`target(ObjectCreation)`、`target(ConstructorCall)`、`typeOf(Expression)`、`receiverType(MethodCall)`、`reason(...)`、`signature(MethodDecl)`、`signature(ConstructorDecl)` |

既存のクラスに足すのはこの表のものと、そのための内部の検索だけ。`Node.call()` は今のまま残す。

## 進め方

1 回で全部は入れない。次の順で分け、各段階の終わりに、ビルド全体が通って、そこまでのクラスが使える状態にする。
切り方と順番は作る人が変えてよい。

1. 土台（`AstNode`、入口、探す・たどる、共通の書き換え）と、式と `Type`。
2. 文。
3. 宣言と、ファイルの先頭（`CompilationUnit`、`PackageDecl`、`ImportDecl`）。
4. 既存の API との行き来、型の解決、README の節と `Demo` の例。

## 確かめ方

`AstTests` を足す。

- **クラスごと**: `find` で見つかること、読み取りの結果（記述、名前、個数、null になる場合）、`parent()` と `children()` のつじつま。
- **抜けがないこと**: 文法の式 14 種類、文 19 種類、宣言の全種類を 1 回以上含む「全部入り」のソースを用意し、
  式・文・宣言の文法ノードがすべて「文法との対応」のとおりのクラスになることを確かめる。
- **木としてのつじつま**: このリポジトリ自身のソース（`src/main/java`）と「全部入り」のソースを読んで、すべての `AstNode` について、
  子の範囲が親の範囲の中にあり、順番どおりで重ならないこと、子の `parent()` が自分であること、例外が出ないことを確かめる。
- **書き換え**: 操作ごとに、結果の文字列を期待と比べる。「止める場面」の表の 1 行ごとに、`UnsupportedOperationException` になること
  （`{}` にする行はその結果）を確かめる。宣言の `insertBefore` が Javadoc の前に入ること。
  何も編集しなければ、`text()` が入力と同じ文字列を返すこと。
- **木で表せない所**: 上に挙げた 6 つの形で、書いたとおりの値が返ること。
- **この設計のきっかけになった場面**が短く書けること:
  呼び出しの名前、レシーバ（`a.a.bar()` を含む）、文である呼び出しだけを消す、第一引数での置き換え（かっこを含む）、
  名前だけの書き換え、型の解決で絞ってからの書き換え。
- 既存の 3 つのテストは、変更なしで通ること。

## 作る人に任せること

- クラスを作るときの内部の仕組み（どこで文法ノードからクラスを決めるか、覚えておく方法）。
- 一覧の表にない細かい読み取りの追加と、その名前（上の名前の付け方に合わせる）。
- 既存の編集対象がない珍しい形に、`CallEdit` / `MethodEdit` を足して編集できるようにするか、`UnsupportedOperationException` のままにするか。
- `Block.insertAtStart` / `insertAtEnd` の実装を `MethodEdit` と共有する方法。
- `replaceWith` でかっこを付ける条件の細部（決まりは「意味が変わらないこと」）。
- 「全部入り」のソースの中身と、段階の切り方。
