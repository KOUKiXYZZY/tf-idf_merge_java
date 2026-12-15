# 構文をクラスで扱う API（AST クラス）実装計画

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `jedit` で見つけたものを `MethodCall` や `If` のようなクラスで読み、そのクラスから書き換えられるようにする。

**Architecture:** 新しいクラスは `AstNode` を親とする別の階層で、文法の木のノードを 1 つ指す（`Node` は継承せず、`node()` で取り出す）。`JavaSource` ごとに 1 つの `Ast` が、構文木を 1 回たどってすべての `AstNode` を作り、親子をつなぐ。読み取りは指すノードから計算し、書き換えは既存の `Node` / `CallEdit` / `MethodEdit` / `FieldEdit` に回す。既存にない編集（宣言の前への挿入、型の宣言などの削除、メソッド以外のブロックへの挿入）だけ、`AstNode` が自分で記録して `JavaSource.text()` で流す。

**Tech Stack:** Java 8 の文法と API、ANTLR 4.9.3（生成済みのパーサ）、Gradle 8.14.3。

**Spec:** `docs/superpowers/specs/2026-12-15-ast-classes-design.md`
クラスの一覧、文法との対応、止める場面の表は設計メモが正。この計画は、設計メモが決めていない型・名前・内部の分け方・テストを決める。実装する人は両方を読む。

## Global Constraints

- ソースは Java 8 の文法と API だけで書く（`var`、record、switch 式、テキストブロック、`List.of` は使わない。代わりは `jedit.Compat`）。依存する jar は増やさない。
- `grammar/*.g4` と `src/generated` は変えない。
- 既存の公開メソッドの動きを変えない。`EditTests`、`ResolveTests`、`MergeTests` の既存のテストは書き換えない（`ResolveTests` には Task 7 でグループを 1 つ足すだけ）。
- 触っていない所の記述（空白、改行、コメント）を変えない。何も編集しなければ `text()` は入力と同じ文字列を返す。
- 新しいクラスの公開メソッドの引数と戻り値に、文法の型（`JavaParser.XxxContext`、`ParserRuleContext`）を出さない。出口は `node()` だけ。
- 黙って壊れたコードを出さない。できない操作は `UnsupportedOperationException`。止めるか迷ったら止める。
- 新しいクラスはすべてパッケージ `jedit` の `public` クラスで、コンストラクタはパッケージ内だけ。同じ構文には常に同じオブジェクトを返す。
- 読み取りは、部品があればそのクラス、なければ null。並びは `List`（なければ空）。
- コメントと文書は日本語、テストの名前は英語。
- コマンドは `sh ./gradlew <タスク> --offline -q`（Windows では `./gradlew <タスク>`）。
- `EditTests` は `src` 以下の `.java` をすべて読み、全メソッドの先頭に文を足し、全呼び出しに引数を足して構文エラーにならないことを確かめている。
  新しく置くファイル（Task 5 の `AllSyntax.java` を含む）もその対象になる。

## Review Focus

設計メモが暗に求めているが、クラスごとのテストだけでは通らない場面。それぞれ、かっこ内のタスクにテストを入れてある。

1. 入れ子になった同じ呼び出しを 1 回の繰り返しで置き換える（`wrap(wrap(a))`）: 外側が優先され、例外は出ず、結果は `wrap(a)`（Task 4）。
2. 変わった形のファイル（空、コメントだけ、`package-info.java`、`module-info.java`）: `ast()` と `find` が例外を出さない（Task 5）。
   ファイルの先頭にある型や import を消す・その前に入れる: Javadoc や空行だけが取り残されない（Task 6）。
3. CRLF とタブのファイル: 新しい編集（メソッド以外のブロックへの挿入、宣言の前への挿入、型の宣言の削除）が、改行コードとインデントを保つ（Task 4、Task 6）。
4. 同じ所に、新しいクラスからの編集と既存の API からの編集を混ぜる: 1 つの結果になり、衝突の例外は出ない（Task 4、Task 6）。
5. ラムダ式と無名クラスの中: `enclosing` はいちばん内側のものを返す。式だけのラムダ式の本体は文ではない
   （`statement()` は null、`remove()` は例外、`replaceWith` はかっこを付けない）（Task 4、Task 5）。

## File Structure

すべて `src/main/java/jedit/`。構文のクラスは 1 クラス 1 ファイル（名前は設計メモの一覧のとおり）。

| ファイル | 役割 | タスク |
|---|---|---|
| `AstNode.java` | すべての親。探す・たどる・共通の書き換え | 1（`replaceWith` は 4） |
| `Ast.java` | `JavaSource` 1 つ分の木。作る、引く、自前の編集を流す | 1 |
| `AstExpressions.java` | 式のノードからクラスを決める | 1、2、3 |
| `AstParts.java` | 型、アノテーション、仮引数、型引数の宣言、パターン、変数のノードからクラスを決める | 2、3 |
| `AstStatements.java` | 文と、文の部品のノードからクラスを決める | 3 |
| `AstDeclarations.java` | 宣言と、ファイルの先頭のノードからクラスを決める | 5 |
| `BlockInserts.java` | ブロックの先頭・末尾への挿入（`MethodEdit` から取り出して共有する） | 4 |
| 構文のクラス 69 個（`AstNode` を除く。うち抽象は `Expression`、`Statement`、`Decl`、`TypeDecl`） | 設計メモ「クラスの一覧」 | 1〜6 |
| `JavaSource.java`（変更） | `ast()`、`find`、`text()` から `Ast.apply` を呼ぶ | 1 |
| `MethodEdit.java`、`Declarations.java`、`Node.java`（変更） | 内部の部品の共有（動きは変えない）。`Node.ast()` | 4、6、7 |
| `CallEdit.java`、`FieldEdit.java`、`resolve/Resolution.java`（変更） | 行き来のためのメソッド | 7 |
| `src/test/java/jedit/AstTests.java` | テスト | 1〜7 |
| `src/test/resources/ast/AllSyntax.java` | すべての構文を含むソース（コンパイルはされない） | 5 |

## Conventions（全タスク共通。各タスクを実装する人には、この節も渡す）

**指すノード。** 各タスクの表の「指すノード」は、そのクラスの `AstNode` が指す文法のノード（`JavaParser.XxxContext` の `Xxx`）。
`Ast` が木を作るとき、ノードがこの表の条件に合えばそのクラスを作る。表にないノードは `AstNode` にならず、その中身は外側の `AstNode` の子になる。

**テストの書き方。** `AstTests` は `EditTests` と同じ形（`main`、`eq`、`edit`、`throwsEx`、最後に `N passed, M failed` と `ALL PASSED` / `FAILED`、失敗があれば終了コード 1）。
この計画では、読み取りのテストを次の形で書く。

```
クラス @ ソース:  式 → 期待 | 式 → 期待 | ...
```

- 1 つの `式 → 期待` が 1 つの `eq(名前, 期待, str(式))`。名前は `"クラス: 式 in ソースの中身"`（例: `"MethodCall: n.name() in obj.bar(2, y)"`）。
- `s` は `JavaSource.parse(ソース)`、`n` は `s.find(クラス.class).get(0)`。
- ソースの包み方: `S("文")` は `"class A {\n    void t() {\n        " + 文 + "\n    }\n}\n"`、`E("式")` は `S("x = " + 式 + ";")`、
  `C("メンバー")` は `"class A { " + メンバー + " }"`。包みのないものは、そのままのソース。
- `str(値)`: null は `null`、`AstNode` は `text()`、`AstNode` の並びは各 `text()` を ` ~ ` でつないだもの、文字列の並びは空白でつないだもの、それ以外は `String.valueOf`。
  期待の `（空）` は空文字列（空の並び）。
- `kind(x)` はクラスの単純名（null なら `null`）、`kinds(並び)` はそれを空白でつないだもの。
- 書き換えのテストは `edit(名前, 前, 後, s -> 操作)`（`EditTests.edit` と同じ）。「UOE」は `throwsEx(名前, UnsupportedOperationException.class, () -> 操作)`。

**確かめ方。** 各タスクの終わりに `sh ./gradlew build --offline -q` を実行し、4 つのテスト（`editTests`、`astTests`、`resolveTests`、`mergeTests`）がどれも
`ALL PASSED` を出して終了コード 0 になることを確かめる。

---

### Task 1: 土台と、名前・呼び出しの式

**Files:**
- Create: `AstNode.java`、`Ast.java`、`AstExpressions.java`、`CompilationUnit.java`、`Expression.java`、`Name.java`、`Literal.java`、`This.java`、`Super.java`、
  `Parenthesized.java`、`FieldAccess.java`、`ArrayAccess.java`、`MethodCall.java`、`ConstructorCall.java`（すべて `src/main/java/jedit/`）
- Modify: `src/main/java/jedit/JavaSource.java`、`build.gradle`
- Test: `src/test/java/jedit/AstTests.java`

**Interfaces:**
- Consumes: `JavaSource.node(ParserRuleContext)`、`JavaSource.tree()`、`Node.text()` / `line()` / `replace(String)`。
- Produces（後のタスクが使う）:

```java
public abstract class AstNode {
    AstNode(JavaSource source, ParserRuleContext context)           // context は指すノード
    public <T extends AstNode> List<T> find(Class<T> kind)           // 子孫を出てくる順に。自分は含まない。同じ位置から始まるものは外側が先
    public <T extends AstNode> List<T> find(Class<T> kind, Predicate<? super T> condition)
    public AstNode parent()                                          // CompilationUnit なら null
    public List<AstNode> children()                                  // 変更できないリスト
    public <T extends AstNode> T enclosing(Class<T> kind)            // 自分は含まない。なければ null
    public String text()                                             // node().text()
    public int line()
    public Node node()                                               // 指すノードの Node
    public AstNode replace(String code)                              // node().replace(code)。this を返す
    public void remove()                                             // ここでは UnsupportedOperationException
    public AstNode insertBefore(String code)                         // 同上
    public AstNode insertAfter(String code)                          // 同上
    // パッケージ内
    final JavaSource source;
    final ParserRuleContext context;
    final <T extends AstNode> T part(ParserRuleContext context, Class<T> kind)   // context が null か、そこを指す AstNode が kind でなければ null
    final <T extends AstNode> List<T> parts(List<? extends ParserRuleContext> contexts, Class<T> kind)  // null になるものは飛ばす
    boolean apply(Rewriter rw)                                       // 自分で持つ編集を流す。ここでは false
}
final class Ast {
    Ast(JavaSource source)                         // 構文木を前順で 1 回たどり、AstNode をすべて作って親子をつなぐ
    CompilationUnit root()
    AstNode at(ParserRuleContext context)          // ちょうどこのノードを指す AstNode。なければ null
    AstNode enclosing(ParserRuleContext context)   // このノード自身か、これを含むいちばん内側の AstNode
    boolean apply(Rewriter rw)                     // すべての AstNode の apply を呼ぶ。どれかが true なら true
}
final class AstExpressions {
    static AstNode create(JavaSource source, ParserRuleContext context)   // 式のノードなら対応するクラス。違えば null
}
// JavaSource に足す
public CompilationUnit ast()
public <T extends AstNode> List<T> find(Class<T> kind)               // ast().find(kind)
public <T extends AstNode> List<T> find(Class<T> kind, Predicate<? super T> condition)
Ast astTree()                                                        // 最初に呼ばれたときに作る
```

`Ast` のコンストラクタは、各ノードで `AstExpressions.create`（Task 2 以降で `AstParts`、`AstStatements`、`AstDeclarations` が加わる）を順に試し、
最初に null でないものを採る。根（`CompilationunitContext`）は `CompilationUnit`。作った `AstNode` の親は、たどっている途中のいちばん近い外側の `AstNode`。
`JavaSource.text()` は、`Node` の編集を流した後に、`Ast` が作られていれば `changed |= ast.apply(rw)` を呼ぶ。

このタスクのクラス（`Expression` は抽象で `AstNode` の子。ほかは `Expression` の子）:

| クラス | 指すノード | メソッド |
|---|---|---|
| `CompilationUnit`（`AstNode` の子） | `Compilationunit` | （読み取りは Task 5） |
| `Name` | `PrimaryExpression`（中身が `identifier`） | `String name()` |
| `Literal` | `PrimaryExpression`（中身が `literal`） | `Literal.Kind kind()`。`enum Kind { INT, FLOAT, CHAR, STRING, TEXT_BLOCK, BOOLEAN, NULL }` |
| `This` | `PrimaryExpression`（`this`）、`MemberReferenceExpression`（`.` の後ろが `this`） | `Expression qualifier()`（`Outer.this` の `Outer`） |
| `Super` | `PrimaryExpression`（`super`） | — |
| `Parenthesized` | `PrimaryExpression`（`( 式 )`） | `Expression inner()` |
| `FieldAccess` | `MemberReferenceExpression`（`.` の後ろが名前、または `super` と `.名前` で引数なし） | `Expression scope()`、`String name()`、`boolean isQualifiedSuper()`（`A.super.x`） |
| `ArrayAccess` | `SquareBracketExpression` | `Expression array()`、`Expression index()` |
| `MethodCall` | `MethodCallExpression`、`MemberReferenceExpression`（`.` の後ろが `名前(...)`、`super.名前(...)`、`<T>名前(...)`）、`PrimaryExpression`（`<T>名前(...)`） | `String name()`、`Expression receiver()`、`List<Expression> arguments()`、`boolean isQualifiedSuper()`（`A.super.foo()`） |
| `ConstructorCall` | 上と同じノードで、名前の位置が `this` / `super` のもの。`PrimaryExpression`（`<T>this(...)`、`<T>super(...)`） | `boolean isThis()`、`boolean isSuper()`、`List<Expression> arguments()` |

`A.super.foo()` と `A.super.x` の `receiver()` / `scope()` は `A`（設計メモ「構文の木で表せない所」）。
`super` の後ろ（文法の `superSuffix`）と `<T>` の後ろ（`explicitGenericInvocationSuffix`）は、どこに現れても同じ分け方にする:
引数だけなら `ConstructorCall`、`.名前(...)` か `名前(...)` なら `MethodCall`、`.名前` だけなら `FieldAccess`。

- [ ] **Step 1: `build.gradle` に `astTests` を足し、`AstTests` を書く**

`build.gradle`: `editTests` と同じ形のタスク `astTests`（`description = '構文のクラスのテスト'`、`mainClass = 'jedit.AstTests'`）を足し、
`check` の `dependsOn` に加える。テストの節のコメントの「3 つとも」を「4 つとも」に直す。

`AstTests`: Conventions の道具（`eq`、`edit`、`throwsEx`、`S`、`E`、`C`、`str`、`kind`、`kinds`）と、次のテスト。

```java
JavaSource s = JavaSource.parse(S("obj.bar(2, y);\n        foo();\n        a.b().c();"));
List<MethodCall> calls = s.find(MethodCall.class);
eq("find: source order, outer first", "obj.bar(2, y) ~ foo() ~ a.b().c() ~ a.b()", str(calls));
eq("find: same as ast().find", "true", str(calls.equals(s.ast().find(MethodCall.class))));
eq("find: same objects every time", "true", str(calls.get(0) == s.find(MethodCall.class).get(0)));
eq("find: with a condition", "foo()", str(s.find(MethodCall.class, c -> c.name().equals("foo"))));
eq("find: by a parent class", "Name Literal Name", kinds(calls.get(0).find(Expression.class)));
eq("find: excludes itself", "a.b()", str(calls.get(2).find(MethodCall.class)));
eq("parent: the enclosing call", "a.b().c()", str(calls.get(3).parent()));
eq("parent: null at the root", "null", str(s.ast().parent()));
eq("children: direct parts", "Name Literal Name", kinds(calls.get(0).children()));
eq("children: parent of a child", "true", str(calls.get(0).children().get(0).parent() == calls.get(0)));
eq("enclosing: nearest of the kind", "a.b().c()", str(calls.get(3).enclosing(MethodCall.class)));
eq("enclosing: none", "null", str(calls.get(0).enclosing(MethodCall.class)));
eq("enclosing: the root", "true", str(calls.get(0).enclosing(CompilationUnit.class) == s.ast()));
eq("line", "4", str(calls.get(1).line()));
eq("node: the whole call", "obj.bar(2, y)", calls.get(0).node().text());
eq("node: qualified call", "true", str(calls.get(0).node().is(JavaParser.MemberReferenceExpressionContext.class)));
eq("node: unqualified call", "true", str(calls.get(1).node().is(JavaParser.MethodCallExpressionContext.class)));
eq("root: text", S("obj.bar(2, y);\n        foo();\n        a.b().c();"), s.ast().text());
eq("no edits: text unchanged", S("obj.bar(2, y);\n        foo();\n        a.b().c();"), s.text());

edit("replace: a call goes with its receiver", S("x = obj.wrap(a);"), S("x = a;"), src -> src.find(MethodCall.class).get(0).replace("a"));
Name x = JavaSource.parse(S("x = obj.wrap(a);")).find(Name.class).get(0);   // 文でも引数でもない
throwsEx("remove: not for a name", UnsupportedOperationException.class, () -> x.remove());
throwsEx("insertBefore: not for a name", UnsupportedOperationException.class, () -> x.insertBefore("y"));
throwsEx("insertAfter: not for a name", UnsupportedOperationException.class, () -> x.insertAfter("y"));
```

```
Name @ E("foo"):                    s.find(Name.class).get(1).name() → foo
Literal @ E("1"):                   n.kind() → INT
Literal @ E("0x1F"):                n.kind() → INT
Literal @ E("1.5f"):                n.kind() → FLOAT
Literal @ E("'c'"):                 n.kind() → CHAR
Literal @ E("\"s\""):               n.kind() → STRING
Literal @ E("true"):                n.kind() → BOOLEAN
Literal @ E("null"):                n.kind() → NULL
Literal @ "class A { String s = \"\"\"\n  t\n  \"\"\"; }":   n.kind() → TEXT_BLOCK
This @ E("this"):                   n.qualifier() → null | n.text() → this
This @ E("Outer.this"):             n.qualifier() → Outer | n.text() → Outer.this
Super @ E("super.foo()"):           n.text() → super | kind(n.parent()) → MethodCall
Parenthesized @ E("(a)"):           n.inner() → a
FieldAccess @ E("a.b.c"):           n.name() → c | n.scope() → a.b | kind(n.scope()) → FieldAccess | n.isQualifiedSuper() → false
FieldAccess @ S("super.x = 1;"):    n.name() → x | kind(n.scope()) → Super | n.isQualifiedSuper() → false
FieldAccess @ S("A.super.x = 1;"):  n.text() → A.super.x | n.name() → x | n.scope() → A | n.isQualifiedSuper() → true
ArrayAccess @ E("a[i][j]"):         n.text() → a[i][j] | n.array() → a[i] | n.index() → j
MethodCall @ E("foo(1)"):           n.name() → foo | n.receiver() → null | n.arguments() → 1 | n.isQualifiedSuper() → false
MethodCall @ E("obj.bar(2, y)"):    n.name() → bar | n.receiver() → obj | n.arguments() → 2 ~ y | n.text() → obj.bar(2, y)
MethodCall @ E("a.a.bar()"):        n.receiver() → a.a | kind(n.receiver()) → FieldAccess | n.arguments() → （空）
MethodCall @ E("super.foo()"):      kind(n.receiver()) → Super
MethodCall @ E("A.super.foo(1)"):   n.name() → foo | n.receiver() → A | n.isQualifiedSuper() → true | n.arguments() → 1
MethodCall @ E("obj.<T>foo(1)"):    n.name() → foo | n.receiver() → obj | n.arguments() → 1
MethodCall @ E("super.<T>foo(1)"):  n.name() → foo | kind(n.receiver()) → Super
MethodCall @ S("<T>foo(1);"):       n.name() → foo | n.receiver() → null | n.text() → <T>foo(1)
ConstructorCall @ "class A { A() { this(1); } }":         n.isThis() → true | n.isSuper() → false | n.arguments() → 1 | n.text() → this(1) | s.find(MethodCall.class) → （空）
ConstructorCall @ "class A { A() { super(1, 2); } }":     n.isThis() → false | n.isSuper() → true | n.arguments() → 1 ~ 2
ConstructorCall @ "class A { A() { outer.super(1); } }":  n.isSuper() → true | n.text() → outer.super(1) | n.arguments() → 1
ConstructorCall @ "class A { A() { <T>this(1); } }":      n.isThis() → true | n.arguments() → 1
ConstructorCall @ "class A { A() { <T>super(1); } }":     n.isSuper() → true | n.arguments() → 1
```

- [ ] **Step 2: 失敗を確かめる**

Run: `sh ./gradlew astTests --offline -q`
Expected: コンパイルエラー（`MethodCall` などのクラスがない）。

- [ ] **Step 3: 実装する**

Interfaces のとおりに書く。このタスクで扱わない式のノード（`BinaryOperatorExpression` など）では `AstExpressions.create` は null を返す。

- [ ] **Step 4: 通ることを確かめる**

Run: `sh ./gradlew build --offline -q`
Expected: 4 つのテストがどれも `ALL PASSED`、終了コード 0。

- [ ] **Step 5: コミット**

```bash
git add build.gradle src/main/java/jedit src/test/java/jedit/AstTests.java
git commit -m "feat: 構文をクラスで扱う土台と、名前・呼び出しの式のクラスの追加"
```

---

### Task 2: 残りの式と、型・アノテーション・仮引数

**Files:**
- Create: `ObjectCreation.java`、`ArrayCreation.java`、`ArrayInitializer.java`、`ClassLiteral.java`、`Unary.java`、`Binary.java`、`Assignment.java`、`InstanceOf.java`、
  `Conditional.java`、`Cast.java`、`Lambda.java`、`MethodReference.java`、`MatchPattern.java`、`Type.java`、`TypeParameter.java`、`Annotation.java`、`Parameter.java`、`AstParts.java`
- Modify: `AstExpressions.java`、`Ast.java`（`AstParts.create` を試す）、`MethodCall.java`（`typeArguments()`）
- Test: `src/test/java/jedit/AstTests.java`

**Interfaces:**
- Consumes: Task 1 の `AstNode`（`part`、`parts`）、`Ast`、`Expression`。
- Produces: 下の表のクラス。`AstParts.create(JavaSource, ParserRuleContext)`（`AstExpressions.create` と同じ形）。

式（`Expression` の子）:

| クラス | 指すノード | メソッド |
|---|---|---|
| `ObjectCreation` | `ObjectCreationExpression`（`creator` が `classCreatorRest` を持つ）、`MemberReferenceExpression`（`.` の後ろが `new`） | `String typeName()`（最後の名前。`new a.b.C<T>()` なら `C`）、`Type type()`（`createdName`。`outer.new D()` では null）、`List<Expression> arguments()`、`Expression outer()`、`boolean hasBody()` |
| `ArrayCreation` | `ObjectCreationExpression`（`creator` が `arrayCreatorRest` を持つ） | `Type elementType()`（`createdName`）、`List<Expression> dimensions()`（大きさを書いた式）、`int dimensionCount()`（`[` の数）、`ArrayInitializer initializer()` |
| `ArrayInitializer` | `ArrayInitializer`、`AnnotationValue`（`{` で始まる）、`ElementValueArrayInitializer` | `List<AstNode> elements()`（式、入れ子の初期値、アノテーション） |
| `ClassLiteral` | `PrimaryExpression`（`型.class`） | `Type type()` |
| `Unary` | `UnaryOperatorExpression`、`PostIncrementDecrementOperatorExpression` | `String operator()`、`Expression operand()`、`boolean isPostfix()` |
| `Binary` | `BinaryOperatorExpression`（代入以外） | `Expression left()`、`String operator()`（`<<`、`>>`、`>>>` は 1 つの文字列）、`Expression right()` |
| `Assignment` | `BinaryOperatorExpression`（演算子が `=` `+=` `-=` `*=` `/=` `&=` `\|=` `^=` `>>=` `>>>=` `<<=` `%=`） | `Expression target()`、`String operator()`、`Expression value()` |
| `InstanceOf` | `InstanceOfOperatorExpression` | `Expression expression()`、`Type type()`、`MatchPattern pattern()`（どちらか一方が null） |
| `Conditional` | `TernaryExpression` | `Expression condition()`、`Expression thenExpression()`、`Expression elseExpression()` |
| `Cast` | `CastExpression` | `Type type()`（最初の型）、`List<Type> types()`、`Expression expression()` |
| `Lambda` | `ExpressionLambda` | `List<Parameter> parameters()`、`AstNode body()`（`Expression` か `Block`。`Block` は Task 3 から） |
| `MethodReference` | `MethodReferenceExpression` | `AstNode scope()`（`Expression` か `Type`）、`String name()`（`T::new` なら `new`）、`List<Type> typeArguments()` |

`MethodCall` に `List<Type> typeArguments()` を足す（`obj.<T, U>foo()` の `T`、`U`）。

部品（`AstNode` の子）:

| クラス | 指すノード | メソッド |
|---|---|---|
| `Type` | `TypeTypeOrVoid`。`TypeArgument`。`TypeType`（親が `TypeTypeOrVoid` のもの、ワイルドカードでない `TypeArgument` の中身、下の `MatchPattern` になるものを除く）。`QualifiedName`（親が `QualifiedNameList` か `CatchType`）。`CreatedName`。`ClassOrInterfaceType`（親が `Resource`）。`ClassType`（親が `MethodReferenceExpression`） | `String name()`、`List<Type> typeArguments()`、`int arrayDimensions()`、`boolean isPrimitive()`、`boolean isVoid()`、`boolean isWildcard()`、`boolean hasSuperBound()`、`List<Type> bounds()`、`List<Annotation> annotations()` |
| `MatchPattern` | `Pattern`。`InstanceOfOperatorExpression` の直下の `TypeType` で、`classType` の最後の `typeIdentifier` の直前が `.` でないもの（`String s`。最後の 1 つが変数名） | `String typeName()`、`Type type()`（2 つ目の形では null）、`String variableName()`（分解の形では null）、`List<MatchPattern> components()` |
| `TypeParameter` | `TypeParameter` | `String name()`、`List<Type> bounds()` |
| `Annotation` | `Annotation` | `String name()`（`@a.B(1)` なら `a.B`）、`List<String> names()`、`AstNode value()`、`AstNode value(String name)` |
| `Parameter` | `FormalParameter`、`RecordComponent`、`LambdaLVTIParameter`、`LambdaParameters` の直下の `identifier` | `String name()`、`Type type()`、`boolean isVarArgs()`、`boolean isFinal()`、`List<Annotation> annotations()` |

`Type` の決まり:
- `name()`: 型引数、`[]`、アノテーションを除いた名前を `.` でつないだもの（`java.util.List<String>[]` なら `java.util.List`、`Outer<A>.Inner<B>` なら `Outer.Inner`）。
  基本型はそのキーワード、`void` は `void`、ワイルドカードは `?`。
- `typeArguments()`: この型に直接書かれた型引数を、書かれた順に（`Outer<A>.Inner<B>` なら `A`、`B`。`<>` なら空）。
- `arrayDimensions()`: この型の記述の `[` の数。`isPrimitive()`: 配列でない基本型だけ true。
- `bounds()`: ワイルドカードの `extends` / `super` の後ろの型（なければ空）。`hasSuperBound()`: `? super T` なら true。
- `annotations()`: この型のノードの中に直接書かれたアノテーション（`int @M []` の `@M`）。修飾子として読まれたものは含まない。

`MatchPattern.typeName()` は `Type.name()` と同じ決まり（`List<String> s` なら `List`）。`Annotation` の決まり: `names()` は書かれた要素の名前（名前なしの値は含まない）。
`value()` は `value("value")` と同じで、`@A(1)` の `1` も `@A(value = 1)` の `1` も返す。`value(name)` の戻り値は式、アノテーション、`ArrayInitializer` のどれか。
`Parameter`: レシーバの宣言（`A this`）は `Parameter` にしない。`annotations()` は仮引数の前に書かれたもの。型を書かないラムダ式の引数は `type()` が null。

- [ ] **Step 1: テストを書く**

```
ObjectCreation @ E("new a.b.C<T>(1) { int f; }"):  n.typeName() → C | n.type() → a.b.C<T> | n.type().name() → a.b.C | n.type().typeArguments() → T | n.arguments() → 1 | n.outer() → null | n.hasBody() → true
ObjectCreation @ E("new C()"):                     n.hasBody() → false | n.arguments() → （空）
ObjectCreation @ E("outer.new D(1)"):              n.text() → outer.new D(1) | n.typeName() → D | n.type() → null | n.outer() → outer | n.arguments() → 1
MethodCall @ E("new C().go()"):                    kind(n.receiver()) → ObjectCreation
ArrayCreation @ E("new int[3][]"):                 n.elementType().name() → int | n.dimensions() → 3 | n.dimensionCount() → 2 | n.initializer() → null | s.find(ObjectCreation.class) → （空）
ArrayCreation @ E("new int[] {1, 2}"):             n.dimensions() → （空） | n.dimensionCount() → 1 | n.initializer() → {1, 2} | n.initializer().elements() → 1 ~ 2
ArrayInitializer @ S("int[][] v = {{1}, {2, 3}};"):  s.find(ArrayInitializer.class) → {{1}, {2, 3}} ~ {1} ~ {2, 3}
ClassLiteral @ E("int.class"):                     n.type().name() → int | n.type().isPrimitive() → true
ClassLiteral @ E("void.class"):                    n.type().isVoid() → true
ClassLiteral @ E("String[].class"):                n.type() → String[] | n.type().name() → String | n.type().arrayDimensions() → 1
Unary @ E("-a"):                                   n.operator() → - | n.operand() → a | n.isPostfix() → false
Unary @ S("i++;"):                                 n.operator() → ++ | n.operand() → i | n.isPostfix() → true
Unary @ S("--i;"):                                 n.operator() → -- | n.isPostfix() → false
Binary @ E("a + b * c"):                           n.left() → a | n.operator() → + | n.right() → b * c
Binary @ E("a << b"):                              n.operator() → <<
Binary @ E("a >>> b"):                             n.operator() → >>>
Binary @ E("a >= b"):                              n.operator() → >=
Assignment @ S("y += 2;"):                         n.target() → y | n.operator() → += | n.value() → 2 | s.find(Binary.class) → （空）
Assignment @ S("a = b = c;"):                      n.target() → a | n.value() → b = c | kind(n.value()) → Assignment
Assignment @ S("y >>>= 1;"):                       n.operator() → >>>=
InstanceOf @ E("a instanceof String"):             n.expression() → a | n.type().name() → String | n.pattern() → null
InstanceOf @ E("a instanceof String s"):           n.type() → null | n.pattern() → String s | n.pattern().typeName() → String | n.pattern().variableName() → s | n.pattern().type() → null | n.find(Type.class) → （空）
InstanceOf @ E("a instanceof List<String> s"):     n.pattern().typeName() → List | n.pattern().variableName() → s | n.pattern().type() → null
InstanceOf @ E("a instanceof final String s"):     n.type() → null | n.pattern() → final String s | n.pattern().type().name() → String | n.pattern().typeName() → String | n.pattern().variableName() → s | n.pattern().components() → （空）
InstanceOf @ E("a instanceof Point(int p, int q)"):  n.pattern().typeName() → Point | n.pattern().type().name() → Point | n.pattern().variableName() → null | n.pattern().components() → int p ~ int q | n.pattern().components().get(0).variableName() → p | n.pattern().components().get(0).type().name() → int
Conditional @ E("a ? b : c"):                      n.condition() → a | n.thenExpression() → b | n.elseExpression() → c
Cast @ E("(T) y"):                                 n.type().name() → T | n.types() → T | n.expression() → y
Cast @ E("(A & B) y"):                             n.type().name() → A | n.types() → A ~ B
Lambda @ E("y -> y + 1"):                          n.parameters() → y | n.parameters().get(0).name() → y | n.parameters().get(0).type() → null | n.body() → y + 1 | kind(n.body()) → Binary
Lambda @ E("(a, b) -> a"):                         n.parameters() → a ~ b
Lambda @ E("(int a, final int b) -> a"):           n.parameters().get(1).name() → b | n.parameters().get(1).type().name() → int | n.parameters().get(1).isFinal() → true | n.parameters().get(0).isFinal() → false
Lambda @ E("(var a, var b) -> a"):                 n.parameters().get(0).name() → a | n.parameters().get(0).type() → null
Lambda @ E("() -> 1"):                             n.parameters() → （空） | kind(n.body()) → Literal
MethodReference @ E("String::valueOf"):            kind(n.scope()) → Name | n.scope() → String | n.name() → valueOf | n.typeArguments() → （空）
MethodReference @ E("int[]::new"):                 kind(n.scope()) → Type | n.name() → new
MethodReference @ E("ArrayList::new"):             kind(n.scope()) → Type
MethodReference @ E("this::<T>foo"):               kind(n.scope()) → This | n.name() → foo | n.typeArguments() → T
MethodCall @ E("obj.<T, U>foo(1)"):                n.typeArguments() → T ~ U
MethodCall @ E("foo(1)"):                          n.typeArguments() → （空）
MethodCall @ S("<T>foo(1);"):                      n.typeArguments() → T
Type @ C("List<? extends T> a;"):                  n.name() → List | n.typeArguments() → ? extends T | n.typeArguments().get(0).isWildcard() → true | n.typeArguments().get(0).hasSuperBound() → false | n.typeArguments().get(0).bounds() → T | n.typeArguments().get(0).name() → ? | n.arrayDimensions() → 0 | n.isPrimitive() → false | n.isWildcard() → false
Type @ C("Map.Entry<K, ? super V>[] b;"):          n.text() → Map.Entry<K, ? super V>[] | n.name() → Map.Entry | n.arrayDimensions() → 1 | n.typeArguments() → K ~ ? super V | n.typeArguments().get(1).hasSuperBound() → true | n.typeArguments().get(0).isWildcard() → false | n.typeArguments().get(0).name() → K
Type @ C("java.util.List<String> c;"):             n.name() → java.util.List
Type @ C("Outer<A>.Inner<B> d;"):                  n.name() → Outer.Inner | n.typeArguments() → A ~ B
Type @ C("int @M [] e;"):                          n.name() → int | n.isPrimitive() → false | n.arrayDimensions() → 1 | n.annotations() → @M
Type @ C("int f;"):                                n.isPrimitive() → true | n.isVoid() → false
Type @ C("List<?> g;"):                            n.typeArguments().get(0).isWildcard() → true | n.typeArguments().get(0).bounds() → （空）
Type @ C("void f() { }"):                          n.isVoid() → true | n.name() → void
Type @ C("int f() { return 0; }"):                 s.find(Type.class) → int
Type @ C("List<String> h;"):                       s.find(Type.class) → List<String> ~ String
Type @ C("void f() throws E, x.F { }"):            s.find(Type.class) → void ~ E ~ x.F | s.find(Type.class).get(2).name() → x.F
TypeParameter @ "class A<T extends B & C, U> { }":  s.find(TypeParameter.class) → T extends B & C ~ U | n.name() → T | n.bounds() → B ~ C | s.find(TypeParameter.class).get(1).bounds() → （空）
Annotation @ C("@X(1) @Y(a = 1, b = {2, 3}) @Z @p.Q(value = 5) void h() { }"):
    s.find(Annotation.class) → @X(1) ~ @Y(a = 1, b = {2, 3}) ~ @Z ~ @p.Q(value = 5)
    n.name() → X | n.names() → （空） | n.value() → 1 | n.value("value") → 1
    以下 a = s.find(Annotation.class) として
    a.get(1).name() → Y | a.get(1).names() → a b | a.get(1).value() → null | a.get(1).value("a") → 1 | kind(a.get(1).value("b")) → ArrayInitializer | ((ArrayInitializer) a.get(1).value("b")).elements() → 2 ~ 3 | a.get(1).value("c") → null
    a.get(2).names() → （空） | a.get(2).value() → null
    a.get(3).name() → p.Q | a.get(3).names() → value | a.get(3).value() → 5
Annotation @ C("@A({@B, @C(1)}) int f;"):          kind(n.value()) → ArrayInitializer | kinds(((ArrayInitializer) n.value()).elements()) → Annotation Annotation | s.find(Annotation.class).size() → 3
Parameter @ C("void f(final T a, @N String c, int... b) { }"):
    s.find(Parameter.class) → final T a ~ @N String c ~ int... b
    以下 p = s.find(Parameter.class) として
    p.get(0).name() → a | p.get(0).isFinal() → true | p.get(0).type().name() → T | p.get(0).isVarArgs() → false
    p.get(1).annotations() → @N | p.get(1).isFinal() → false
    p.get(2).name() → b | p.get(2).isVarArgs() → true | p.get(2).type().name() → int
Parameter @ "record P(@X int a, String... b) { }":  s.find(Parameter.class) → @X int a ~ String... b | n.name() → a | n.annotations() → @X | n.type().name() → int | s.find(Parameter.class).get(1).isVarArgs() → true
Parameter @ C("void h(A this, int x) { }"):        s.find(Parameter.class) → int x
```

- [ ] **Step 2: 失敗を確かめる** — Run: `sh ./gradlew astTests --offline -q`、Expected: コンパイルエラー（`ObjectCreation` などがない）。
- [ ] **Step 3: 実装する** — 上の表と決まりのとおり。`Ast` は `AstExpressions.create`、`AstParts.create` の順に試す。
- [ ] **Step 4: 通ることを確かめる** — Run: `sh ./gradlew build --offline -q`、Expected: 4 つとも `ALL PASSED`。
- [ ] **Step 5: コミット**

```bash
git add src/main/java/jedit src/test/java/jedit/AstTests.java
git commit -m "feat: 残りの式と、型・アノテーション・仮引数のクラスの追加"
```

---

### Task 3: 文（読み取り）

**Files:**
- Create: `Statement.java`、`Block.java`、`LocalVariable.java`、`LocalTypeStatement.java`、`ExpressionStatement.java`、`If.java`、`For.java`、`ForEach.java`、`While.java`、
  `DoWhile.java`、`Try.java`、`Switch.java`、`Synchronized.java`、`Return.java`、`Throw.java`、`Yield.java`、`Break.java`、`Continue.java`、`Assert.java`、`Labeled.java`、
  `Empty.java`、`CatchClause.java`、`Resource.java`、`SwitchCase.java`、`SwitchExpression.java`、`Variable.java`、`AstStatements.java`
- Modify: `Ast.java`（`AstStatements.create` を試す）、`AstExpressions.java`（`SwitchExpression`）、`AstParts.java`（`Variable`）、`Expression.java`（`statement()`）
- Test: `src/test/java/jedit/AstTests.java`

**Interfaces:**
- Consumes: Task 1、2 のクラス。
- Produces: 下の表のクラス。`Expression.statement()`。`AstStatements.create(JavaSource, ParserRuleContext)`。

`Statement` は抽象で `AstNode` の子。文のクラスは `Statement` の子で、`Block`、`LocalVariable`、`LocalTypeStatement` 以外は `Statement`（文法の `statement`）を指す。

| クラス | 指すノード（`Statement` の中身） | メソッド |
|---|---|---|
| `Block` | `Statement`（中身が `block`）。それ以外の `Block`（メソッドの本体など。文としては書かれていない） | `List<Statement> statements()` |
| `LocalVariable` | `BlockStatement`（`localVariableDeclaration ;`） | `Type type()`（`var` なら null）、`List<Variable> variables()`、`boolean isFinal()`、`List<Annotation> annotations()` |
| `LocalTypeStatement` | `BlockStatement`（`localTypeDeclaration`） | （`declaration()` は Task 5） |
| `ExpressionStatement` | `式 ;` | `Expression expression()` |
| `If` | `if` | `Expression condition()`、`Statement thenBranch()`、`Statement elseBranch()` |
| `For` | `for`（`forControl` が `enhancedForControl` でない） | `List<AstNode> init()`（`Variable` か `Expression`）、`Expression condition()`、`List<Expression> update()`、`Statement body()` |
| `ForEach` | `for`（`enhancedForControl`） | `String variableName()`、`Type variableType()`（`var` なら null）、`Expression iterable()`、`Statement body()` |
| `While` / `DoWhile` | `while` / `do` | `Expression condition()`、`Statement body()` |
| `Try` | `try`（2 つの形とも） | `List<Resource> resources()`、`Block block()`、`List<CatchClause> catches()`、`Block finallyBlock()` |
| `Switch` | `switch (...) { ... }` の古い形。`switchExpression ;?` の形 | `Expression selector()`、`List<SwitchCase> cases()` |
| `Synchronized` | `synchronized` | `Expression lock()`、`Block body()` |
| `Return` / `Throw` / `Yield` | `return` / `throw` / `yield` | `Expression value()` |
| `Break` / `Continue` | `break` / `continue` | `String label()` |
| `Assert` | `assert` | `Expression condition()`、`Expression message()` |
| `Labeled` | `名前 : 文` | `String label()`、`Statement statement()` |
| `Empty` | `;` | — |

部品と式:

| クラス | 指すノード | メソッド |
|---|---|---|
| `CatchClause`（`AstNode` の子） | `CatchClause` | `String parameterName()`、`List<Type> exceptionTypes()`、`Block body()` |
| `Resource`（`AstNode` の子） | `Resource` | `String name()`、`Type type()`、`Expression initializer()` |
| `SwitchCase`（`AstNode` の子） | `SwitchBlockStatementGroup`、`SwitchLabeledRule`、`Statement` の直下の `SwitchLabel` | `List<AstNode> labels()`、`boolean isDefault()`、`boolean hasNull()`、`String variableName()`、`boolean isArrow()`、`Expression guard()`、`List<Statement> statements()` |
| `SwitchExpression`（`Expression` の子） | `ExpressionSwitch` | `Expression selector()`、`List<SwitchCase> cases()` |
| `Variable`（`AstNode` の子） | `VariableDeclarator`（`Pattern` の中のものを除く）、`ConstantDeclarator`、`LocalVariableDeclaration`（`var x = ...` の形） | `String name()`、`Type type()`（宣言の型。`var` なら null）、`int arrayDimensions()`（名前の後ろの `[` の数）、`Expression initializer()` |

`Expression.statement()`: `ExpressionStatement` を返す。指すノードの親が `Statement` で、その `statementExpression` がこの式のときだけ。違えば null。

決まり:
- `SwitchCase.labels()`: `case` の後ろに書かれた式、型（`case String s:` の `String`）、`MatchPattern` を書かれた順に。`default` と `case null, default` の `null` は入らない。
  `hasNull()`: `null` のラベルがあれば true（`case null ->` のように式として読まれた場合も）。`variableName()`: `case String s:` の `s`（古い形だけ）。
  `isArrow()`: `->` で書かれていれば true。`statements()`: 右側または下に並ぶ文。`case A -> { ... }` なら、その `Block` 1 つ。
- 1 つの `SwitchBlockStatementGroup`（`case 1: case 2: 文`）は `SwitchCase` 1 つで、`labels()` が 2 つになる。木のとおりに扱う
  （最後に文のない `case` があると、この文法では全体が `SwitchLabeledRule` の並びとして読まれ、`case` ごとに 1 つになる）。
- `For.init()`: 宣言なら `Variable` の並び（型は `Variable.type()`）、式なら式の並び。
- `Variable.type()`: `int a, b;` の `a` と `b` は同じ `Type` オブジェクトを返す。

- [ ] **Step 1: テストを書く**

```
Block @ S("{ a(); b(); }"):          s.find(Block.class).size() → 2 | kinds(n.statements()) → Block | s.find(Block.class).get(1).statements() → a(); ~ b(); | n.node().is(JavaParser.BlockContext.class) → true | s.find(Block.class).get(1).node().is(JavaParser.StatementContext.class) → true
LocalVariable @ S("final int a = 1, b[];"):  n.text() → final int a = 1, b[]; | n.type().name() → int | n.isFinal() → true | n.variables() → a = 1 ~ b[] | n.variables().get(0).name() → a | n.variables().get(0).initializer() → 1 | n.variables().get(1).name() → b | n.variables().get(1).arrayDimensions() → 1 | n.variables().get(1).initializer() → null | n.variables().get(0).type() == n.type() → true
LocalVariable @ S("var v = 2;"):     n.type() → null | n.variables().size() → 1 | n.variables().get(0).name() → v | n.variables().get(0).initializer() → 2 | n.variables().get(0).type() → null
LocalVariable @ S("@X List<String> xs;"):  n.annotations() → @X | n.isFinal() → false
LocalTypeStatement @ S("class L { }"):  n.text() → class L { }
ExpressionStatement @ S("foo(bar());"):  n.text() → foo(bar()); | kind(n.expression()) → MethodCall | s.find(MethodCall.class).get(0).statement() → foo(bar()); | s.find(MethodCall.class).get(1).statement() → null
MethodCall @ S("int v = calc();"):   n.statement() → null
If @ S("if (a) b(); else if (c) d(); else { e(); }"):  n.condition() → a | n.thenBranch() → b(); | kind(n.thenBranch()) → ExpressionStatement | kind(n.elseBranch()) → If | ((If) n.elseBranch()).condition() → c | kind(((If) n.elseBranch()).elseBranch()) → Block | s.find(If.class).size() → 2 | n.thenBranch().parent() == n → true
If @ S("if (a) b();"):               n.elseBranch() → null
For @ S("for (int i = 0, j = 1; i < 3; i++, j--) { }"):  kinds(n.init()) → Variable Variable | n.init() → i = 0 ~ j = 1 | ((Variable) n.init().get(0)).type().name() → int | n.condition() → i < 3 | n.update() → i++ ~ j-- | kind(n.body()) → Block
For @ S("for (i = 0; ; ) foo();"):   kinds(n.init()) → Assignment | n.condition() → null | n.update() → （空） | n.body() → foo();
For @ S("for (var i = 0; ; ) foo();"):  kinds(n.init()) → Variable | ((Variable) n.init().get(0)).name() → i | ((Variable) n.init().get(0)).type() → null | ((Variable) n.init().get(0)).initializer() → 0
ForEach @ S("for (final String e : xs) foo();"):  n.variableName() → e | n.variableType().name() → String | n.iterable() → xs | n.body() → foo(); | s.find(For.class) → （空）
ForEach @ S("for (var e : xs) foo();"):  n.variableType() → null
While @ S("while (a) { }"):          n.condition() → a | kind(n.body()) → Block
DoWhile @ S("do foo(); while (a);"):  n.body() → foo(); | n.condition() → a | s.find(While.class) → （空）
Try @ S("try (R r = open(); var q = open2(); other) { a(); } catch (final A | b.B e) { } finally { c(); }"):
    n.resources() → R r = open() ~ var q = open2() ~ other | n.block() → { a(); } | n.catches().size() → 1 | n.finallyBlock() → { c(); }
    n.resources().get(0).name() → r | n.resources().get(0).type().name() → R | n.resources().get(0).initializer() → open()
    n.resources().get(1).name() → q | n.resources().get(1).type() → null
    n.resources().get(2).name() → other | n.resources().get(2).type() → null | n.resources().get(2).initializer() → null
    n.catches().get(0).parameterName() → e | n.catches().get(0).exceptionTypes() → A ~ b.B | n.catches().get(0).body() → { }
Try @ S("try { } finally { }"):      n.resources() → （空） | n.catches() → （空） | n.finallyBlock() → { }
Switch @ S("switch (v) { case 1: case 2: foo(); break; default: bar(); }"):
    n.selector() → v | n.cases().size() → 2
    n.cases().get(0).labels() → 1 ~ 2 | n.cases().get(0).isDefault() → false | n.cases().get(0).isArrow() → false | n.cases().get(0).statements() → foo(); ~ break;
    n.cases().get(1).isDefault() → true | n.cases().get(1).labels() → （空） | n.cases().get(1).statements() → bar();
Switch @ S("switch (v) { case 1, 2 -> foo(); default -> { bar(); } }"):
    n.cases().get(0).labels() → 1 ~ 2 | n.cases().get(0).isArrow() → true | kinds(n.cases().get(0).statements()) → ExpressionStatement
    n.cases().get(1).isDefault() → true | kinds(n.cases().get(1).statements()) → Block
Switch @ S("switch (v) { case 1: case 2: foo(); case 3: }"):  n.cases().size() → 3 | n.cases().get(0).statements() → （空） | n.cases().get(0).isArrow() → false
Switch @ S("switch (v) { case 1 }"):  n.cases().size() → 1 | n.cases().get(0).labels() → 1 | n.cases().get(0).statements() → （空）
Switch @ S("switch (o) { case String t: foo(); break; }"):  kinds(n.cases().get(0).labels()) → Type | n.cases().get(0).variableName() → t
Switch @ S("switch (o) { case String t -> foo(); case Point(int a, int b) when a > 0 -> bar(); }"):
    kinds(n.cases().get(0).labels()) → MatchPattern | n.cases().get(0).variableName() → null | ((MatchPattern) n.cases().get(0).labels().get(0)).variableName() → t | n.cases().get(0).guard() → null
    n.cases().get(1).guard() → a > 0 | ((MatchPattern) n.cases().get(1).labels().get(0)).components() → int a ~ int b
Switch @ S("switch (v) { case null -> foo(); case null, default -> bar(); }"):
    n.cases().get(0).hasNull() → true | kinds(n.cases().get(0).labels()) → Literal | n.cases().get(0).isDefault() → false
    n.cases().get(1).hasNull() → true | n.cases().get(1).isDefault() → true | n.cases().get(1).labels() → （空）
ExpressionStatement @ S("switch (v) { case 1 -> foo(); };"):  kind(n.expression()) → SwitchExpression | s.find(Switch.class) → （空）
SwitchExpression @ C("int t() { return switch (v) { case 1 -> 2; default -> { yield 3; } }; }"):  n.selector() → v | n.cases().size() → 2 | kinds(n.cases().get(0).statements()) → ExpressionStatement | s.find(Yield.class).get(0).value() → 3
Synchronized @ S("synchronized (lock) { }"):  n.lock() → lock | n.body() → { }
Return @ S("return;"):               n.value() → null
Return @ S("return a;"):             n.value() → a
Throw @ S("throw new E();"):         kind(n.value()) → ObjectCreation
Break @ S("outer: while (true) { break outer; }"):  n.label() → outer
Break @ S("while (true) { break; }"):  n.label() → null
Continue @ S("while (true) { continue; }"):  n.label() → null
Assert @ S("assert a : b;"):         n.condition() → a | n.message() → b
Assert @ S("assert a;"):             n.message() → null
Labeled @ S("outer: while (true) { break outer; }"):  n.label() → outer | kind(n.statement()) → While
Empty @ S(";"):                      s.find(Empty.class).size() → 1
Lambda @ E("(a, b) -> { }"):         kind(n.body()) → Block
Variable @ E("a instanceof final String t"):  s.find(Variable.class) → （空）
```

- [ ] **Step 2: 失敗を確かめる** — Run: `sh ./gradlew astTests --offline -q`、Expected: コンパイルエラー（`Block` などがない）。
- [ ] **Step 3: 実装する** — 上の表と決まりのとおり。`Ast` は `AstExpressions`、`AstParts`、`AstStatements` の順に試す。
- [ ] **Step 4: 通ることを確かめる** — Run: `sh ./gradlew build --offline -q`、Expected: 4 つとも `ALL PASSED`。
- [ ] **Step 5: コミット**

```bash
git add src/main/java/jedit src/test/java/jedit/AstTests.java
git commit -m "feat: 文のクラスの追加"
```

---

### Task 4: 式と文の書き換え

**Files:**
- Create: `src/main/java/jedit/BlockInserts.java`
- Modify: `AstNode.java`（`replaceWith`）、`Expression.java`、`Statement.java`、`Block.java`、`MethodCall.java`、`ConstructorCall.java`、`ObjectCreation.java`、
  `MethodEdit.java`（`applyInserts` の中身を `BlockInserts` に移して呼ぶ。動きは変えない）
- Test: `src/test/java/jedit/AstTests.java`

**Interfaces:**
- Consumes: `JavaSource.callAt(ParserRuleContext)`、`JavaSource.methodAt(ParserRuleContext)`、`CallEdit`、`MethodEdit`、`Node` の編集、`Rewriter`、`Layout`。
- Produces:

```java
// AstNode
public AstNode replaceWith(AstNode other)        // this を返す
// Expression
public void remove()
// Statement
public void remove()
public AstNode insertBefore(String code)
public AstNode insertAfter(String code)
// Block
public Block insertAtStart(String code)
public Block insertAtEnd(String code)
// MethodCall（ConstructorCall と ObjectCreation は rename 以外の 4 つ。戻り値は自分のクラス）
public CallEdit edit()                           // calls() / creations() が返すものと同じ。なければ null（<T>this(...)、<T>super(...)）
public MethodCall rename(String newName)
public MethodCall addArgument(String code)
public MethodCall addArgument(int index, String code)
public MethodCall removeArgument(int index)
// BlockInserts（MethodEdit.applyInserts の中身そのまま）
static void apply(JavaSource source, Rewriter rw, JavaParser.BlockContext body, List<String> startStatements, List<String> endStatements)
```

`edit()` が null のとき、`rename` / `addArgument` / `removeArgument` は `UnsupportedOperationException`。

**`replaceWith(other)` の決まり:**
1. this が `Expression` で `statement() != null` のとき、other が `MethodCall`、`ConstructorCall`、`ObjectCreation`、`Assignment`、演算子が `++` か `--` の `Unary` の
   どれでもなければ `UnsupportedOperationException`。
2. 置き換える記述は `other.text()`。次のすべてに当てはまるときだけ `(` `)` で囲む。
   - this も other も `Expression`。
   - this の指すノードの親が式のノード（`JavaParser.ExpressionContext`）。
   - this が、`ArrayAccess` の添字でも、`Assignment` の右辺でもない。
   - other の指すノードが `PrimaryExpression`、`SquareBracketExpression`、`MemberReferenceExpression`、`MethodCallExpression` のどれでもない。
3. `replace(記述)` を呼ぶ。

**文の `remove()` と `insertBefore` / `insertAfter`** は、文の置き場所で決まる。置き場所は、文法の `blockStatement` のノード
（指すノードが `Statement` ならその親。`LocalVariable` と `LocalTypeStatement` では指すノードそのもの）の親で見る。

| 置き場所 | `remove()` | `insertBefore` / `insertAfter` |
|---|---|---|
| 並び（`blockStatement` の親が `Block`、`SwitchBlockStatementGroup`、`:` で書かれた `SwitchLabeledRule` の `SwitchRuleOutcome`） | `node().remove()` | `node().insertBefore(code)` / `insertAfter(code)` |
| ほかの文の本体（指すノードの親が `Statement`。間に `blockStatement` がない） | `node().remove()`（既存の動き: `{}` にする。`else` の後ろなら `else` ごと消す） | UOE |
| `->` の右側（`blockStatement` の親が、`->` で書かれた `SwitchLabeledRule` の `SwitchRuleOutcome`） | その `switch` が文（文法の `switchExpression` のノードの親が `Statement`）なら `node().replace("{}")`。式（親が `ExpressionSwitch`）なら UOE | UOE |
| 文として書かれていない `Block`（`Block` を指す） | UOE | UOE |

**`Expression.remove()`:** `statement() != null` なら `statement().remove()`。指すノードの親が `ExpressionList`、その親が `Arguments` で、その呼び出しの `CallEdit` があるなら、
その `removeArgument(位置)`。それ以外は `UnsupportedOperationException`。

**`Block.insertAtStart` / `insertAtEnd`:** メソッドかコンストラクタの本体（`methodAt` で `MethodEdit` が見つかる）なら、その `insertAtStart` / `insertAtEnd` に回す。
それ以外は `Block` が自分で記録し、`apply(Rewriter)` で `BlockInserts.apply` を呼ぶ。

**同じ `AstNode` に `replace` と `remove` の両方が呼ばれたとき:** 呼んだ順に関係なく `remove` が優先（`Node` と同じ決まり）。
`remove()` を `node().remove()` 以外で行う場合（`->` の右側、引数、Task 6 の宣言）も同じにする: `AstNode` が消したことを覚え、
それまでの置き換えを `node().replace(null)` で取り消し、その後の `replace` / `replaceWith` は記録しない
（そのままだと、同じ範囲への 2 つの編集になって `RewriteException` になる場合がある）。

- [ ] **Step 1: テストを書く**

`edit(名前, 前, 後, 操作)`。`call(s, "wrap")` は `s.find(MethodCall.class, c -> c.name().equals("wrap")).get(0)`、`unwrap(c)` は `c.replaceWith(c.arguments().get(0))`。

| 名前 | 前 | 操作 | 後 |
|---|---|---|---|
| replaceWith: receiver goes too | `S("x = obj.wrap(a);")` | `unwrap(call(s, "wrap"))` | `S("x = a;")` |
| replaceWith: parentheses for an operand | `S("y = wrap(a + b) * 2;")` | 同上 | `S("y = (a + b) * 2;")` |
| replaceWith: parentheses for a receiver | `S("y = wrap(a + b).trim();")` | 同上 | `S("y = (a + b).trim();")` |
| replaceWith: none for a name or a member | `S("y = wrap(a.b).trim();")` | 同上 | `S("y = a.b.trim();")` |
| replaceWith: none in an argument | `S("use(wrap(a + b));")` | 同上 | `S("use(a + b);")` |
| replaceWith: none in an initializer | `S("int v = wrap(a + b);")` | 同上 | `S("int v = a + b;")` |
| replaceWith: none on the right of an assignment | `S("y = wrap(a + b);")` | 同上 | `S("y = a + b;")` |
| replaceWith: none in a condition | `S("if (wrap(a \|\| b)) { }")` | 同上 | `S("if (a \|\| b) { }")` |
| replaceWith: none in an index | `S("y = arr[wrap(i + 1)];")` | 同上 | `S("y = arr[i + 1];")` |
| replaceWith: unary inside unary | `S("y = -wrap(-z);")` | 同上 | `S("y = -(-z);")` |
| replaceWith: statement stays a statement (call) | `S("wrap(foo(1));")` | 同上 | `S("foo(1);")` |
| replaceWith: statement stays a statement (increment) | `S("wrap(i++);")` | 同上 | `S("i++;")` |
| replaceWith: nested calls, outer wins | `S("y = wrap(wrap(a));")` | `s.find(MethodCall.class, c -> c.name().equals("wrap")).forEach(c -> unwrap(c))` | `S("y = wrap(a);")` |
| replaceWith: edits inside are dropped | `S("y = wrap(foo(1));")` | `unwrap(call(s, "wrap")); call(s, "foo").rename("g");` | `S("y = foo(1);")` |
| replaceWith: lambda body | `S("list.forEach(v -> wrap(v));")` | `unwrap(call(s, "wrap"))` | `S("list.forEach(v -> v);")` |
| replaceWith: a statement with its part | `S("if (a) { b(); }")` | `If i = s.find(If.class).get(0); i.replaceWith(i.thenBranch());` | `S("{ b(); }")` |
| statement remove: the line goes | `S("a();\n        b();")` | `s.find(ExpressionStatement.class).get(0).remove()` | `S("b();")` |
| statement remove: local variable | `S("int v = 1;\n        b();")` | `s.find(LocalVariable.class).get(0).remove()` | `S("b();")` |
| statement remove: block written as a statement | `S("{ a(); }\n        b();")` | `s.find(Block.class).get(1).remove()` | `S("b();")` |
| statement remove: body without braces | `S("if (x) foo();")` | `s.find(ExpressionStatement.class).get(0).remove()` | `S("if (x) {}")` |
| statement remove: after else | `S("if (x) { a(); } else b();")` | `s.find(ExpressionStatement.class).get(1).remove()` | `S("if (x) { a(); }")` |
| statement remove: middle of a line | `S("if (x) { a(); b(); }")` | `s.find(ExpressionStatement.class).get(0).remove()` | `S("if (x) { b(); }")` |
| statement remove: arrow case of a switch statement | `S("switch (v) { case 1 -> foo(); default -> bar(); }")` | `s.find(ExpressionStatement.class).get(0).remove()` | `S("switch (v) { case 1 -> {} default -> bar(); }")` |
| remove wins over replace: a statement | `S("a();\n        b();")` | `Statement st = s.find(ExpressionStatement.class).get(0); st.remove(); st.replace("c();");` | `S("b();")` |
| remove wins over replace: arrow case | `S("switch (v) { case 1 -> foo(); default -> bar(); }")` | `Statement st = s.find(ExpressionStatement.class).get(0); st.remove(); st.replace("baz();");` | `S("switch (v) { case 1 -> {} default -> bar(); }")` |
| remove wins over replace: the only argument | `S("use(wrap(a));")` | `MethodCall c = call(s, "wrap"); c.replace("b"); c.remove();` | `S("use();")` |
| insertBefore: new line | `S("a();")` | `s.find(ExpressionStatement.class).get(0).insertBefore("b();")` | `S("b();\n        a();")` |
| insertAfter: new line | `S("a();")` | `s.find(ExpressionStatement.class).get(0).insertAfter("c();")` | `S("a();\n        c();")` |
| insertBefore: middle of a line | `S("if (x) { a(); b(); }")` | `s.find(ExpressionStatement.class).get(1).insertBefore("c();")` | `S("if (x) { a(); c(); b(); }")` |
| insertBefore: under a colon case | `S("switch (v) {\n        case 1:\n            foo();\n            break;\n        }")` | `s.find(ExpressionStatement.class).get(0).insertBefore("bar();")` | `S("switch (v) {\n        case 1:\n            bar();\n            foo();\n            break;\n        }")` |
| expression remove: a statement | `S("foo();\n        b();")` | `call(s, "foo").remove()` | `S("b();")` |
| expression remove: an argument | `S("use(a, wrap(b), c);")` | `call(s, "wrap").remove()` | `S("use(a, c);")` |
| expression remove: an argument of new | `S("y = new C(a, b);")` | `s.find(Name.class, n -> n.name().equals("b")).get(0).remove()` | `S("y = new C(a);")` |
| block insert: another block | `S("if (x) {\n            a();\n        }")` | `((Block) s.find(If.class).get(0).thenBranch()).insertAtStart("s();").insertAtEnd("e();")` | `S("if (x) {\n            s();\n            a();\n            e();\n        }")` |
| block insert: empty block on one line | `S("while (x) { }")` | `((Block) s.find(While.class).get(0).body()).insertAtStart("a();")` | `S("while (x) {\n            a();\n        }")` |
| block insert: lambda body | `S("r = () -> {\n            a();\n        };")` | `((Block) s.find(Lambda.class).get(0).body()).insertAtEnd("b();")` | `S("r = () -> {\n            a();\n            b();\n        };")` |
| block insert: method body, mixed with MethodEdit | `S("a();")` | `s.find(Block.class).get(0).insertAtStart("s();"); s.methods("t").get(0).insertAtEnd("e();");` | `S("s();\n        a();\n        e();")` |
| block insert: CRLF and tabs | `"class A {\r\n\tvoid t() {\r\n\t\tif (x) {\r\n\t\t\ta();\r\n\t\t}\r\n\t}\r\n}\r\n"` | `((Block) s.find(If.class).get(0).thenBranch()).insertAtStart("s();").insertAtEnd("e();")` | `"class A {\r\n\tvoid t() {\r\n\t\tif (x) {\r\n\t\t\ts();\r\n\t\t\ta();\r\n\t\t\te();\r\n\t\t}\r\n\t}\r\n}\r\n"` |
| call: rename | `S("y = obj.bar(1) + bar(2);")` | `s.find(MethodCall.class).forEach(c -> c.rename("qux"))` | `S("y = obj.qux(1) + qux(2);")` |
| call: arguments | `S("obj.bar(1, 2);")` | `call(s, "bar").addArgument("x").addArgument(0, "z").removeArgument(0)` | `S("obj.bar(z, 2, x);")` |
| call: new | `S("y = new C(1);")` | `s.find(ObjectCreation.class).get(0).addArgument("2")` | `S("y = new C(1, 2);")` |
| call: this(...) | `"class A { A() { this(1); } }"` | `s.find(ConstructorCall.class).get(0).removeArgument(0)` | `"class A { A() { this(); } }"` |
| call: mixed with CallEdit | `S("obj.bar(1);")` | `call(s, "bar").rename("qux"); s.calls("bar").get(0).addArgument("9");` | `S("obj.qux(1, 9);")` |

例外と読み取り:

```
UOE "replaceWith: a name cannot be a statement"   → S("wrap(a);") で unwrap(call(s, "wrap"))
UOE "statement remove: arrow case of a switch expression" → S("y = switch (v) { case 1 -> foo(); default -> bar(); };") で s.find(ExpressionStatement.class).get(1).remove()
UOE "statement remove: method body"               → S("a();") で s.find(Block.class).get(0).remove()
UOE "statement remove: try block"                 → S("try { a(); } finally { }") で s.find(Try.class).get(0).block().remove()
UOE "insertBefore: body without braces"           → S("if (x) foo();") で s.find(ExpressionStatement.class).get(0).insertBefore("a();")
UOE "insertAfter: body without braces"            → 同じ文に insertAfter("a();")
UOE "insertBefore: arrow case"                    → S("switch (v) { case 1 -> foo(); }") で s.find(ExpressionStatement.class).get(0).insertBefore("a();")
UOE "insertBefore: method body"                   → S("a();") で s.find(Block.class).get(0).insertBefore("b();")
UOE "expression remove: an initializer"           → S("int v = calc();") で call(s, "calc").remove()
UOE "expression remove: an operand"               → S("y = a + b;") で s.find(Name.class, n -> n.name().equals("a")).get(0).remove()
UOE "expression remove: a for update"             → S("for (;; i++, j--) { }") で s.find(Unary.class).get(0).remove()
UOE "expression remove: an enum constant argument" → "enum E { A(1) }" で s.find(Literal.class).get(0).remove()
UOE "expression remove: lambda body"              → S("list.forEach(v -> wrap(v));") で call(s, "wrap").remove()
UOE "call: no edit for <T>this(...)"              → "class A { A() { <T>this(1); } }" で s.find(ConstructorCall.class).get(0).addArgument("2")
MethodCall @ S("list.forEach(v -> wrap(v));"):     call(s, "wrap").statement() → null
MethodCall @ S("obj.bar(1);"):                     n.edit() == s.calls().get(0) → true
ObjectCreation @ E("new C(1)"):                    n.edit() == s.creations().get(0) → true
ConstructorCall @ "class A { A() { <T>this(1); } }":  n.edit() → null
```

- [ ] **Step 2: 失敗を確かめる** — Run: `sh ./gradlew astTests --offline -q`、Expected: コンパイルエラー（`replaceWith`、`insertAtStart` などがない）。
- [ ] **Step 3: 実装する** — 上の決まりのとおり。`MethodEdit` は `applyInserts` の中身を `BlockInserts.apply` に移すだけにする。
- [ ] **Step 4: 通ることを確かめる** — Run: `sh ./gradlew build --offline -q`、Expected: 4 つとも `ALL PASSED`（`EditTests` の件数が変わらないこと）。
- [ ] **Step 5: コミット**

```bash
git add src/main/java/jedit src/test/java/jedit/AstTests.java
git commit -m "feat: 式と文のクラスからの書き換えの追加"
```

---

### Task 5: 宣言と、ファイルの先頭（読み取り）

**Files:**
- Create: `Decl.java`、`TypeDecl.java`、`ClassDecl.java`、`InterfaceDecl.java`、`EnumDecl.java`、`RecordDecl.java`、`AnnotationDecl.java`、`MethodDecl.java`、`ConstructorDecl.java`、
  `FieldDecl.java`、`Initializer.java`、`AnnotationMember.java`、`EnumConstant.java`、`PackageDecl.java`、`ImportDecl.java`、`AstDeclarations.java`、
  `src/test/resources/ast/AllSyntax.java`
- Modify: `Ast.java`（`AstDeclarations.create` を試す）、`CompilationUnit.java`、`ObjectCreation.java`（`members()`）、`LocalTypeStatement.java`（`declaration()`）
- Test: `src/test/java/jedit/AstTests.java`

**Interfaces:**
- Consumes: Task 1〜3 のクラス。`JavaSource.methodAt(ParserRuleContext)`、`JavaSource.fields()`。
- Produces: 下の表のクラス。`AstDeclarations.create(JavaSource, ParserRuleContext)`。

`Decl` は抽象で `AstNode` の子: `List<String> modifiers()`（`public` などのキーワードを書かれた順に。インターフェースの `default` も含む。アノテーションは含まない）、
`List<Annotation> annotations()`、`boolean hasModifier(String)`、`isPublic()`、`isProtected()`、`isPrivate()`、`isStatic()`、`isAbstract()`、`isFinal()`。
修飾子は、指すノードから宣言そのもののノードまでの間に書かれたものをすべて拾う（インターフェースのメソッドは 2 つの階層に分かれて書かれる）。

| クラス（親） | 指すノード | メソッド（`Decl` のものに加えて） |
|---|---|---|
| `TypeDecl`（`Decl`、抽象） | `TypeDeclaration`、`LocalTypeDeclaration`、中身が型の宣言の `ClassBodyDeclaration` / `InterfaceBodyDeclaration` / `AnnotationTypeElementDeclaration` | `String name()`、`List<TypeParameter> typeParameters()`、`List<Decl> members()`、`List<MethodDecl> methods()`、`List<ConstructorDecl> constructors()`、`List<FieldDecl> fields()`、`List<TypeDecl> types()` |
| `ClassDecl`（`TypeDecl`） | 上のうち `class` | `Type superclass()`、`List<Type> interfaces()`、`List<Type> permits()` |
| `InterfaceDecl`（`TypeDecl`） | `interface` | `List<Type> extendsTypes()`、`List<Type> permits()` |
| `EnumDecl`（`TypeDecl`） | `enum` | `List<Type> interfaces()`、`List<EnumConstant> constants()` |
| `RecordDecl`（`TypeDecl`） | `record` | `List<Parameter> components()`、`List<Type> interfaces()` |
| `AnnotationDecl`（`TypeDecl`） | `@interface` | — |
| `MethodDecl`（`Decl`） | 中身がメソッドの `ClassBodyDeclaration` / `InterfaceBodyDeclaration` | `String name()`、`Type returnType()`、`List<TypeParameter> typeParameters()`、`List<Parameter> parameters()`、`List<Type> thrown()`、`Block body()`、`MethodEdit edit()` |
| `ConstructorDecl`（`Decl`） | 中身がコンストラクタの `ClassBodyDeclaration`、`CompactConstructorDeclaration` | `String name()`、`List<TypeParameter> typeParameters()`、`List<Parameter> parameters()`、`List<Type> thrown()`、`Block body()`、`boolean isCompact()`、`MethodEdit edit()` |
| `FieldDecl`（`Decl`） | 中身がフィールドの `ClassBodyDeclaration`、定数の `InterfaceBodyDeclaration`、定数の `AnnotationTypeElementDeclaration` | `Type type()`、`List<Variable> variables()`、`List<String> names()`、`FieldEdit edit()` |
| `Initializer`（`Decl`） | `ClassBodyDeclaration`（`static`? `block`） | `Block body()` |
| `AnnotationMember`（`Decl`） | `AnnotationTypeElementDeclaration`（`型 名前() default 値;`） | `String name()`、`Type type()`、`AstNode defaultValue()` |
| `EnumConstant`（`AstNode`） | `EnumConstant` | `String name()`、`List<Expression> arguments()`、`List<Decl> members()`、`List<Annotation> annotations()` |
| `PackageDecl`（`AstNode`） | `PackageDeclaration` | `String name()`、`List<Annotation> annotations()` |
| `ImportDecl`（`AstNode`） | `ImportDeclaration` | `String name()`（`.*` を除く）、`boolean isStatic()`、`boolean isOnDemand()` |

足すメソッド: `CompilationUnit` に `PackageDecl packageDecl()`、`List<ImportDecl> imports()`、`List<TypeDecl> types()`。`ObjectCreation` に `List<Decl> members()`（無名クラスの本体）。
`LocalTypeStatement` に `TypeDecl declaration()`。

決まり:
- `;` だけの宣言は `AstNode` にしない。`members()` は本体に書かれた順（enum は定数の後ろの部分。定数は `constants()`）。`methods()` などは `members()` を種類で絞ったもの。
- `edit()`: `src.methods()` / `constructors()` / `fields()` が返すものと同じオブジェクト。record の短いコンストラクタと `@interface` の中の定数では null。
- `MethodDecl.parameters()` にレシーバの宣言（`A this`）は入らない。`returnType()` は `void` でも `Type`。本体がなければ `body()` は null。
- `Initializer` の `modifiers()` は、`static { }` なら `static`、`{ }` なら空（だから `isStatic()` で見分けられる）。

- [ ] **Step 1: テストを書く**

```
CompilationUnit @ "@P package a.b;\nimport static a.B.*;\nimport c.D;\n;\n@X public final class A<T extends B & C> extends S implements I, J permits K { }\ninterface Z { }\n":
    n = s.ast() として n.packageDecl().name() → a.b | n.packageDecl().annotations() → @P | n.imports() → import static a.B.*; ~ import c.D; | kinds(n.types()) → ClassDecl InterfaceDecl
    n.imports().get(0).name() → a.B | n.imports().get(0).isStatic() → true | n.imports().get(0).isOnDemand() → true
    n.imports().get(1).name() → c.D | n.imports().get(1).isStatic() → false | n.imports().get(1).isOnDemand() → false
    以下 c = (ClassDecl) n.types().get(0) として
    c.text() → @X public final class A<T extends B & C> extends S implements I, J permits K { }
    c.name() → A | c.modifiers() → public final | c.annotations() → @X | c.isPublic() → true | c.isFinal() → true | c.isStatic() → false | c.hasModifier("final") → true
    c.typeParameters() → T extends B & C | c.superclass() → S | c.interfaces() → I ~ J | c.permits() → K | c.members() → （空）
CompilationUnit @ "class A { }":  s.ast().packageDecl() → null | s.ast().imports() → （空）
InterfaceDecl @ "public interface I<T> extends A, B permits C { int X = 1, Y[] = {2}; public default <U> void f(U u) throws E { } @O static int g() { return 1; } void h(); class N { } ; }":
    n.extendsTypes() → A ~ B | n.permits() → C | kinds(n.members()) → FieldDecl MethodDecl MethodDecl MethodDecl ClassDecl | n.types() → class N { }
    n.fields().get(0).names() → X Y | n.fields().get(0).type().name() → int | n.fields().get(0).variables().get(1).arrayDimensions() → 1 | kind(n.fields().get(0).variables().get(1).initializer()) → ArrayInitializer | n.fields().get(0).edit() == s.fields().get(0) → true
    以下 m = n.methods() として
    m.get(0).text() → public default <U> void f(U u) throws E { } | m.get(0).name() → f | m.get(0).modifiers() → public default | m.get(0).typeParameters() → U | m.get(0).thrown() → E | m.get(0).returnType().isVoid() → true | m.get(0).body() → { }
    m.get(1).modifiers() → static | m.get(1).annotations() → @O | m.get(1).isStatic() → true | m.get(2).body() → null
EnumDecl @ "enum E implements I { @X A(1) { void f() { } }, B, ; int x; E(int a) { } }":
    n.interfaces() → I | n.constants().size() → 2 | kinds(n.members()) → FieldDecl ConstructorDecl | n.constructors().get(0).name() → E
    n.constants().get(0).name() → A | n.constants().get(0).arguments() → 1 | kinds(n.constants().get(0).members()) → MethodDecl | n.constants().get(0).annotations() → @X
    n.constants().get(1).name() → B | n.constants().get(1).members() → （空）
EnumDecl @ "enum E { A, B }":  n.members() → （空） | n.constants().size() → 2
RecordDecl @ "public record P<T>(@X int a, String... b) implements I { public P { } P(int a) { this(a, null); } static int s; void f() { } }":
    n.components() → @X int a ~ String... b | n.interfaces() → I | n.typeParameters() → T | kinds(n.members()) → ConstructorDecl ConstructorDecl FieldDecl MethodDecl
    以下 k = n.constructors() として
    k.get(0).isCompact() → true | k.get(0).name() → P | k.get(0).modifiers() → public | k.get(0).parameters() → （空） | k.get(0).body() → { } | k.get(0).edit() → null
    k.get(1).isCompact() → false | k.get(1).edit() == s.constructors().get(0) → true
AnnotationDecl @ "@interface Ann { String value() default \"x\"; int[] nums() default {1, 2}; Other o() default @Other(1); int K = 1; class N { } ; }":
    n.name() → Ann | kinds(n.members()) → AnnotationMember AnnotationMember AnnotationMember FieldDecl ClassDecl
    以下 a = s.find(AnnotationMember.class) として
    a.get(0).name() → value | a.get(0).type().name() → String | a.get(0).defaultValue() → "x" | kind(a.get(1).defaultValue()) → ArrayInitializer | kind(a.get(2).defaultValue()) → Annotation
    n.fields().get(0).names() → K | n.fields().get(0).edit() → null
ClassDecl @ "class A { static { } { } ; public static <T> T f(final T a, int... b) throws E, x.F { return a; } abstract int g()[]; <T> A(T t) { } private int a = 1, b[]; @X(1) void h(A this, int x) { } }":
    kinds(n.members()) → Initializer Initializer MethodDecl MethodDecl ConstructorDecl FieldDecl MethodDecl
    n.members().get(0).isStatic() → true | ((Initializer) n.members().get(0)).body() → { } | n.members().get(1).isStatic() → false
    以下 m = n.methods() として
    m.get(0).text() → public static <T> T f(final T a, int... b) throws E, x.F { return a; } | m.get(0).modifiers() → public static | m.get(0).typeParameters() → T | m.get(0).returnType().name() → T | m.get(0).parameters() → final T a ~ int... b | m.get(0).thrown() → E ~ x.F | kinds(m.get(0).body().statements()) → Return | m.get(0).edit() == s.methods("f").get(0) → true
    m.get(1).isAbstract() → true | m.get(1).body() → null | m.get(1).returnType().name() → int
    m.get(2).parameters() → int x | m.get(2).annotations() → @X(1)
    n.constructors().get(0).name() → A | n.constructors().get(0).typeParameters() → T | n.constructors().get(0).parameters() → T t | n.constructors().get(0).isCompact() → false
    n.fields().get(0).isPrivate() → true | n.fields().get(0).names() → a b | n.fields().get(0).variables().get(0).initializer() → 1 | n.fields().get(0).variables().get(0).type() == n.fields().get(0).type() → true
ClassDecl @ "class A { class B { } void t() { class L { } Object o = new Object() { int f; void g() { } }; } }":
    n.types() → class B { } | s.find(ClassDecl.class).size() → 3 | s.find(LocalTypeStatement.class).get(0).declaration().name() → L
    s.find(ObjectCreation.class).get(0).hasBody() → true | kinds(s.find(ObjectCreation.class).get(0).members()) → FieldDecl MethodDecl
MethodCall @ "class A { void t() { Runnable r = new Runnable() { public void run() { foo(); } }; } }":
    n.enclosing(MethodDecl.class).name() → run | n.enclosing(ClassDecl.class).name() → A | kind(n.enclosing(ObjectCreation.class)) → ObjectCreation
MethodCall @ "class A { void t() { r = () -> { foo(); }; } }":
    n.enclosing(MethodDecl.class).name() → t | kind(n.enclosing(Lambda.class)) → Lambda
```

変わった形のファイル（どれも例外が出ないこと）:

```
"":                                  s.ast().text() → （空） | s.find(AstNode.class) → （空） | s.ast().types() → （空） | s.ast().packageDecl() → null
"// only a comment\n":               s.find(AstNode.class) → （空） | s.text() → // only a comment\n
"@Deprecated package a.b;\n":        s.ast().packageDecl().name() → a.b | s.ast().packageDecl().annotations() → @Deprecated | s.ast().types() → （空）
"module a.b { requires c; }\n":      s.ast().types() → （空） | s.ast().imports() → （空）
"import a.B;\nmodule a.b { }\n":     s.ast().imports() → import a.B;
```

`src/test/resources/ast/AllSyntax.java` を作る（Java として正しい形で、設計メモ「文法との対応」と「構文の木で表せない所」の形をすべて含むソース）。
次のテストが中身を縛る。

```java
JavaSource all = JavaSource.parse(Paths.get("src/test/resources/ast/AllSyntax.java"));
// 1. 文法の種類がすべて現れる。構文木のノードのクラスを集めた集合が、次を含む:
//    式 14 種類（ExpressionContext の子クラスすべて）
//    宣言: MethodDeclaration, GenericMethodDeclaration, FieldDeclaration, ConstructorDeclaration, GenericConstructorDeclaration,
//          CompactConstructorDeclaration, ConstDeclaration, InterfaceMethodDeclaration, GenericInterfaceMethodDeclaration,
//          AnnotationMethodRest, AnnotationConstantRest, ClassDeclaration, InterfaceDeclaration, EnumDeclaration,
//          RecordDeclaration, AnnotationTypeDeclaration, LocalTypeDeclaration, EnumConstant（どれも ...Context）
// 2. 抽象でないクラスがすべて 1 回以上見つかる: テストの中に、抽象の 5 つ（AstNode、Expression、Statement、Decl、TypeDecl）を除く
//    65 個のクラスを配列で並べ、それぞれ all.find(クラス.class) が空でない（CompilationUnit は all.ast() が null でない）
// 3. 形の違うものがそろっている（文 19 種類のうち、同じクラスになる形を含む）:
//    Try に resources() が空のものと空でないもの、
//    SwitchCase に、node() が SwitchBlockStatementGroupContext のもの、isArrow() が true のもの、hasNull() のもの、variableName() が null でないもの、
//    Switch に、cases() の先頭が isArrow() のものとそうでないもの、
//    ConstructorDecl に isCompact() のもの、MethodCall に isQualifiedSuper() のもの、ObjectCreation に type() が null のもの、
//    InstanceOf に type() が null で pattern().type() も null のもの
```

抜けとつじつま（`AllSyntax.java` と、`src/main/java` 以下のすべての `.java` について。ファイルごとに 1 件と数える）:

```java
// 4. 抜けがない: 構文木のすべてのノード ctx について、s.astTree().at(ctx) が
//    ExpressionContext なら Expression、StatementContext なら Statement、
//    localVariableDeclaration を持つ BlockStatementContext なら LocalVariable、localTypeDeclaration を持つものなら LocalTypeStatement、
//    TypeDeclarationContext と LocalTypeDeclarationContext なら TypeDecl、CompactConstructorDeclarationContext なら ConstructorDecl、
//    EnumConstantContext なら EnumConstant、
//    子が ';' だけでない ClassBodyDeclarationContext / InterfaceBodyDeclarationContext / AnnotationTypeElementDeclarationContext なら Decl
// 5. つじつま: 根と s.find(AstNode.class) のすべての n について、
//    n.children() の各 c で c.parent() == n、c のトークンの範囲が n の範囲の中、隣り合う子は順番どおりで重ならない
// 6. 例外が出ない: すべての n について、引数なしで戻り値のある public メソッドをリフレクションですべて呼ぶ
// 7. 読むだけなら変わらない: 上をすべて行った後の s.text() が、読んだ文字列と同じ
```

- [ ] **Step 2: 失敗を確かめる** — Run: `sh ./gradlew astTests --offline -q`、Expected: コンパイルエラー（`ClassDecl` などがない）。
- [ ] **Step 3: 実装する** — 上の表と決まりのとおり。`Ast` は `AstExpressions`、`AstParts`、`AstStatements`、`AstDeclarations` の順に試す。
- [ ] **Step 4: 通ることを確かめる** — Run: `sh ./gradlew build --offline -q`、Expected: 4 つとも `ALL PASSED`（`EditTests` が `AllSyntax.java` も往復できること）。
- [ ] **Step 5: コミット**

```bash
git add src/main/java/jedit src/test/java/jedit/AstTests.java src/test/resources/ast/AllSyntax.java
git commit -m "feat: 宣言とファイルの先頭のクラスの追加"
```

---

### Task 6: 宣言まわりの書き換え

**Files:**
- Modify: `Decl.java`、`MethodDecl.java`、`ConstructorDecl.java`、`ImportDecl.java`、`Annotation.java`、
  `Declarations.java`（範囲を直接受け取る形を足す）、`Node.java`（`fit` をパッケージ内から呼べるようにする）
- Test: `src/test/java/jedit/AstTests.java`

**Interfaces:**
- Consumes: `MethodEdit` / `FieldEdit` の編集、`Declarations.remove` / `firstToken`、`Node.remove` / `insertBefore` / `insertAfter`、`Ast.apply`。
- Produces:

```java
// Decl
public void remove()
public AstNode insertBefore(String code)
public AstNode insertAfter(String code)
// MethodDecl（ConstructorDecl は rename 以外。戻り値は自分のクラス）
public MethodDecl rename(String newName)
public MethodDecl addParameter(String code)
public MethodDecl addParameter(int index, String code)
public MethodDecl removeParameter(int index)
public MethodDecl insertAtStart(String statement)
public MethodDecl insertAtEnd(String statement)
public MethodDecl replaceBody(String block)
// ImportDecl
public void remove()
public AstNode insertBefore(String code)
public AstNode insertAfter(String code)
// Annotation
public void remove()
// Declarations（既存の remove と firstToken は、whole(context) を渡してこれを呼ぶ形にする。動きは変えない）
static void removeRange(JavaSource source, Rewriter rw, ParserRuleContext whole)
static int firstTokenOf(JavaSource from, ParserRuleContext whole)
```

決まり:
- `Decl.remove()`: `MethodDecl` / `ConstructorDecl` / `FieldDecl` で `edit()` があれば `edit().remove()`。それ以外（`TypeDecl`、`Initializer`、record の短いコンストラクタ、
  `@interface` の中の定数）は自分で記録し、`apply(Rewriter)` で `Declarations.removeRange(source, rw, 指すノード)` を呼ぶ。`AnnotationMember` は UOE。
  `Declarations.whole(...)` は使わない（ローカルの型や `@interface` の中の型では、外側のメンバーまで広がってしまう）。
  ファイルの先頭の宣言（`Declarations.firstTokenOf(source, 指すノード)` が 0。宣言と、それに続くコメントの前に何もない）だけは `removeRange` を使わず、
  トークン 0 から宣言の終わりまでと、その直後の空白のトークンを消す（`removeRange` のままだと Javadoc だけが残り、次の宣言の説明に見えてしまう）。
  `replace` も呼ばれていたら `remove` が優先（Task 4 の決まり）。
- `Decl.insertBefore(code)`: 自分で記録し、`apply(Rewriter)` で、`Declarations.firstTokenOf(source, 指すノード)` のトークンの前に入れる。
  そのトークンが行の先頭にあれば `fit(code, インデント) + 改行 + インデント`、行の途中なら `strip(code) + " "`（`Node.apply` の前への挿入と同じ書式）。
  ファイルの最初のトークンは、行の先頭として扱う。
- `Decl.insertAfter(code)`: `node().insertAfter(code)`。
- `MethodDecl` / `ConstructorDecl` の種類ごとの編集は `edit()` に回す。`edit()` が null（record の短いコンストラクタ）なら UOE。
- `ImportDecl`: `insertBefore` / `insertAfter` は `node()` に回す。`remove()` も `node().remove()` だが、ファイルの最初のトークンで、行にほかに何もないときは、
  その行の改行までを消す（`Node.remove()` は先頭の行に空行を残すため）。
- `Annotation.remove()`: `node().remove()`。
- `EnumConstant`、`PackageDecl` の `remove()` と挿入は、`AstNode` のまま UOE。

- [ ] **Step 1: テストを書く**

| 名前 | 前 | 操作 | 後 |
|---|---|---|---|
| decl remove: method with modifiers and doc | `"class A {\n    /** doc */\n    @Deprecated\n    public static void target() {\n    }\n\n    void keep() {\n    }\n}\n"` | `s.find(MethodDecl.class).get(0).remove()` | `"class A {\n\n    void keep() {\n    }\n}\n"` |
| decl remove: field | `"class A {\n    /** doc */\n    private int x;\n    int y;\n}\n"` | `s.find(FieldDecl.class).get(0).remove()` | `"class A {\n    int y;\n}\n"` |
| decl remove: nested type with doc | `"class A {\n    int x;\n\n    /** doc */\n    @X\n    static class B {\n    }\n\n    int y;\n}\n"` | `s.find(ClassDecl.class).get(1).remove()` | `"class A {\n    int x;\n\n    int y;\n}\n"` |
| decl remove: top-level type | `"class A { }\n\n/** doc */\npublic class B { }\n"` | `s.find(ClassDecl.class).get(1).remove()` | `"class A { }\n"` |
| decl remove: local type | `S("a();\n        class L {\n        }\n        b();")` | `s.find(ClassDecl.class).get(1).remove()` | `S("a();\n        b();")` |
| decl remove: initializer | `"class A {\n    static {\n        init();\n    }\n\n    int x;\n}\n"` | `s.find(Initializer.class).get(0).remove()` | `"class A {\n\n    int x;\n}\n"` |
| decl remove: compact constructor | `"record P(int a) {\n    public P {\n    }\n\n    void f() { }\n}\n"` | `s.find(ConstructorDecl.class).get(0).remove()` | `"record P(int a) {\n\n    void f() { }\n}\n"` |
| decl remove: constant in an annotation type | `"@interface Ann {\n    int K = 1;\n    String value();\n}\n"` | `s.find(FieldDecl.class).get(0).remove()` | `"@interface Ann {\n    String value();\n}\n"` |
| decl remove: CRLF and tabs | `"class A {\r\n\tint x;\r\n\r\n\t/** doc */\r\n\tstatic class B {\r\n\t}\r\n\r\n\tint y;\r\n}\r\n"` | `s.find(ClassDecl.class).get(1).remove()` | `"class A {\r\n\tint x;\r\n\r\n\tint y;\r\n}\r\n"` |
| decl remove: wins over an edit by MethodEdit | `"class A {\n    void f() {\n    }\n\n    int y;\n}\n"` | `s.find(MethodDecl.class).get(0).remove(); s.methods("f").get(0).rename("g");` | `"class A {\n\n    int y;\n}\n"` |
| decl remove: first type of the file, with its doc | `"/** doc */\nclass A { }\n\nclass B { }\n"` | `s.find(ClassDecl.class).get(0).remove()` | `"class B { }\n"` |
| decl remove: first type of the file | `"class A { }\n\nclass B { }\n"` | `s.find(ClassDecl.class).get(0).remove()` | `"class B { }\n"` |
| decl remove: a header comment apart stays | `"// Copyright\n\n/** doc */\nclass A { }\n\nclass B { }\n"` | `s.find(ClassDecl.class).get(0).remove()` | `"// Copyright\n\nclass B { }\n"` |
| decl remove: the only type | `"/** doc */\nclass A { }\n"` | `s.find(ClassDecl.class).get(0).remove()` | `""` |
| decl remove: wins over replace | `"class A { void f() { } int y; }\n"` | `MethodDecl m = s.find(MethodDecl.class).get(0); m.replace("void g() { }"); m.remove();` | `"class A {  int y; }\n"`（`{` の後ろの空白は 2 つ） |
| decl insertBefore: above the doc | `"class A {\n    /** doc */\n    void f() {\n    }\n}\n"` | `s.find(MethodDecl.class).get(0).insertBefore("int added;")` | `"class A {\n    int added;\n    /** doc */\n    void f() {\n    }\n}\n"` |
| decl insertBefore: several lines | 同上 | `s.find(MethodDecl.class).get(0).insertBefore("void added() {\n    go();\n}")` | `"class A {\n    void added() {\n        go();\n    }\n    /** doc */\n    void f() {\n    }\n}\n"` |
| decl insertBefore: below a comment apart | `"class A {\n    // section\n\n    void f() {\n    }\n}\n"` | `s.find(MethodDecl.class).get(0).insertBefore("int added;")` | `"class A {\n    // section\n\n    int added;\n    void f() {\n    }\n}\n"` |
| decl insertBefore: below a detached comment | `"class A {\n    // --- section\n    void f() {\n    }\n}\n"` | `s.detachComments(c -> c.startsWith("// ---")); s.find(MethodDecl.class).get(0).insertBefore("int added;");` | `"class A {\n    // --- section\n    int added;\n    void f() {\n    }\n}\n"` |
| decl insertBefore: CRLF and tabs | `"class A {\r\n\t/** doc */\r\n\tvoid f() {\r\n\t}\r\n}\r\n"` | `s.find(MethodDecl.class).get(0).insertBefore("int added;")` | `"class A {\r\n\tint added;\r\n\t/** doc */\r\n\tvoid f() {\r\n\t}\r\n}\r\n"` |
| decl insertBefore: a type | `"class A { }\n\n/** doc */\nclass B { }\n"` | `s.find(ClassDecl.class).get(1).insertBefore("class C { }")` | `"class A { }\n\nclass C { }\n/** doc */\nclass B { }\n"` |
| decl insertBefore: first type of the file | `"/** doc */\nclass A { }\n"` | `s.find(ClassDecl.class).get(0).insertBefore("class C { }")` | `"class C { }\n/** doc */\nclass A { }\n"` |
| decl insertAfter: after the line comment | `"class A {\n    int x; // keep\n}\n"` | `s.find(FieldDecl.class).get(0).insertAfter("int y;")` | `"class A {\n    int x; // keep\n    int y;\n}\n"` |
| method decl: rename, parameter, body | `"class A {\n    void calc(int a) {\n    }\n}\n"` | `s.find(MethodDecl.class).get(0).rename("compute").addParameter("int b").insertAtStart("go();")` | `"class A {\n    void compute(int a, int b) {\n        go();\n    }\n}\n"` |
| method decl: mixed with MethodEdit | `"class A {\n    void f(int a) {\n    }\n}\n"` | `s.find(MethodDecl.class).get(0).rename("g"); s.methods("f").get(0).removeParameter(0);` | `"class A {\n    void g() {\n    }\n}\n"` |
| method decl: insertBefore and insertAtStart | `"class A {\n    void f() {\n    }\n}\n"` | `s.find(MethodDecl.class).get(0).insertAtStart("go();").insertBefore("int x;")` | `"class A {\n    int x;\n    void f() {\n        go();\n    }\n}\n"` |
| constructor decl: parameter | `"class A {\n    A(int a) {\n    }\n}\n"` | `s.find(ConstructorDecl.class).get(0).removeParameter(0).replaceBody("{ init(); }")` | `"class A {\n    A() { init(); }\n}\n"` |
| import remove: second | `"import a.B;\nimport c.D;\n\nclass A { }\n"` | `s.find(ImportDecl.class).get(1).remove()` | `"import a.B;\n\nclass A { }\n"` |
| import remove: first line of the file | `"import a.B;\nimport c.D;\n\nclass A { }\n"` | `s.find(ImportDecl.class).get(0).remove()` | `"import c.D;\n\nclass A { }\n"` |
| import remove: after the package | `"package p;\n\nimport a.B;\nimport c.D;\n\nclass A { }\n"` | `s.find(ImportDecl.class).get(0).remove()` | `"package p;\n\nimport c.D;\n\nclass A { }\n"` |
| import insertAfter | `"import a.B;\n\nclass A { }\n"` | `s.find(ImportDecl.class).get(0).insertAfter("import c.D;")` | `"import a.B;\nimport c.D;\n\nclass A { }\n"` |
| import insertBefore | `"import a.B;\n\nclass A { }\n"` | `s.find(ImportDecl.class).get(0).insertBefore("import c.D;")` | `"import c.D;\nimport a.B;\n\nclass A { }\n"` |
| annotation remove: its own line | `"class A {\n    @Deprecated\n    void f() { }\n\n    @X void g() { }\n}\n"` | `s.find(Annotation.class).get(0).remove()` | `"class A {\n    void f() { }\n\n    @X void g() { }\n}\n"` |
| annotation remove: same line | 同上 | `s.find(Annotation.class).get(1).remove()` | `"class A {\n    @Deprecated\n    void f() { }\n\n    void g() { }\n}\n"` |

```
UOE "decl remove: annotation member"      → "@interface Ann { String value(); }" で s.find(AnnotationMember.class).get(0).remove()
UOE "decl remove: enum constant"          → "enum E { A, B }" で s.find(EnumConstant.class).get(0).remove()
UOE "decl remove: package"                → "package p;\nclass A { }\n" で s.ast().packageDecl().remove()
UOE "constructor decl: compact has no parameters to edit" → "record P(int a) { public P { } }" で s.find(ConstructorDecl.class).get(0).addParameter("int b")
UOE "constructor decl: compact insertAtStart"             → 同じものに insertAtStart("x();")
edit "constructor decl: compact body through its block"   → "record P(int a) {\n    public P {\n    }\n}\n" で s.find(ConstructorDecl.class).get(0).body().insertAtStart("x();") → "record P(int a) {\n    public P {\n        x();\n    }\n}\n"
```

- [ ] **Step 2: 失敗を確かめる** — Run: `sh ./gradlew astTests --offline -q`、Expected: コンパイルエラー（`rename` などがない）か、`UnsupportedOperationException` による FAIL。
- [ ] **Step 3: 実装する** — 上の決まりのとおり。
- [ ] **Step 4: 通ることを確かめる** — Run: `sh ./gradlew build --offline -q`、Expected: 4 つとも `ALL PASSED`。
- [ ] **Step 5: コミット**

```bash
git add src/main/java/jedit src/test/java/jedit/AstTests.java
git commit -m "feat: 宣言のクラスからの書き換えの追加"
```

---

### Task 7: 既存の API・型の解決との行き来、文書

**Files:**
- Modify: `src/main/java/jedit/Node.java`、`CallEdit.java`、`MethodEdit.java`、`FieldEdit.java`、`src/main/java/jedit/resolve/Resolution.java`、
  `src/main/java/jedit/demo/Demo.java`、`README.md`
- Test: `src/test/java/jedit/AstTests.java`、`src/test/java/jedit/resolve/ResolveTests.java`（グループを 1 つ足す。既存のテストは変えない）

**Interfaces:**
- Consumes: `JavaSource.astTree()`、`Ast.enclosing`、各クラスの `edit()`、`Resolution` の既存のメソッド。
- Produces:

```java
// Node
public AstNode ast()                    // このノード自身か、これを含むいちばん内側の AstNode
// CallEdit / MethodEdit / FieldEdit
public Expression ast()                 // CallEdit: MethodCall、ConstructorCall、ObjectCreation のどれか
public Decl ast()                       // MethodEdit: MethodDecl か ConstructorDecl
public FieldDecl ast()                  // FieldEdit
// Resolution（既存のメソッドに回す。edit() が null なら target と receiverType は null、reason は "not visited"）
public ResolvedMethod target(MethodCall call)
public ResolvedMethod target(ObjectCreation creation)
public ResolvedMethod target(ConstructorCall call)
public String receiverType(MethodCall call)
public String reason(MethodCall call)
public String reason(ObjectCreation creation)
public String reason(ConstructorCall call)
public String typeOf(Expression expression)        // typeOf(expression.node().context())
public ResolvedMethod signature(MethodDecl method)
public ResolvedMethod signature(ConstructorDecl constructor)
```

- [ ] **Step 1: テストを書く**

`AstTests`:

```
S("y = obj.bar(new C(2));") で:
    s.findAll(JavaParser.MethodCallContext.class).get(0).ast() == s.find(MethodCall.class).get(0) → true
    s.calls().get(0).ast() == s.find(MethodCall.class).get(0) → true
    kind(s.creations().get(0).ast()) → ObjectCreation
    s.findAll(JavaParser.ArgumentsContext.class).get(0).ast() == s.find(MethodCall.class).get(0) → true
    s.node(s.tree()).ast() == s.ast() → true
"class A { int x; A() { this(1); } void f() { } }" で:
    s.methods().get(0).ast() == s.find(MethodDecl.class).get(0) → true
    kind(s.constructors().get(0).ast()) → ConstructorDecl
    s.fields().get(0).ast() == s.find(FieldDecl.class).get(0) → true
    kind(s.calls().get(0).ast()) → ConstructorCall
AllSyntax.java で: 根と find(AstNode.class) のすべての n について n.node().ast() == n
```

```java
edit("scenario: drop the calls that are statements, unwrap the others",
        S("wrap(a);\n        y = obj.wrap(b + c) * 2;\n        z = a.a.wrap(d);"),
        S("y = (b + c) * 2;\n        z = d;"),
        s -> {
            for (MethodCall c : s.find(MethodCall.class, x -> x.name().equals("wrap"))) {
                if (c.statement() != null) {
                    c.statement().remove();
                } else {
                    c.replaceWith(c.arguments().get(0));
                }
            }
        });
```

`ResolveTests`: `main` の `child(...)` の次に `astClasses(resolver, JavaSource.parse(USE))` を足す。

```java
private static void astClasses(TypeResolver resolver, JavaSource src) {
    Resolution r = resolver.resolve(src);
    // 既存の API と同じ答えになる
    for (CallEdit c : src.calls()) {
        if (c.ast() instanceof MethodCall) {
            MethodCall m = (MethodCall) c.ast();
            eq("ast target of " + c.text(), String.valueOf(r.target(c)), String.valueOf(r.target(m)));
            eq("ast type of " + c.text(), String.valueOf(r.typeOf(c)), String.valueOf(r.typeOf((Expression) m)));
            eq("ast receiver of " + c.text(), String.valueOf(r.receiverType(c)), String.valueOf(r.receiverType(m)));
            eq("ast reason of " + c.text(), String.valueOf(r.reason(c)), String.valueOf(r.reason(m)));
        }
    }
    for (CallEdit c : src.creations()) {
        eq("ast target of new " + c.text(), String.valueOf(r.target(c)), String.valueOf(r.target((ObjectCreation) c.ast())));
    }
    for (MethodEdit m : src.methods()) {
        eq("ast signature of " + m.name(), String.valueOf(r.signature(m)), String.valueOf(r.signature((MethodDecl) m.ast())));
    }
    // 型の解決で絞ってから書き換える
    MethodCall first = src.find(MethodCall.class, c -> c.name().equals("first")).get(0);
    eq("ast: target owner", "p.Base", r.target(first).owner());
    eq("ast: type of a name", "java.lang.String", r.typeOf(src.find(Name.class, n -> n.name().equals("name")).get(0)));
}
```

- [ ] **Step 2: 失敗を確かめる** — Run: `sh ./gradlew astTests resolveTests --offline -q`、Expected: コンパイルエラー（`ast()`、`target(MethodCall)` などがない）。
- [ ] **Step 3: 実装する** — Interfaces のとおり。
- [ ] **Step 4: `Demo` に例を足す**

`Demo.main` の、空のメソッドに文を足す所の後ろに足す。

```java
// 構文のクラスで探す: total を更新している文の後ろに、表示を足す
for (Assignment a : src.find(Assignment.class, x -> x.target().text().equals("total"))) {
    a.statement().insertAfter("System.out.println(total);");
}
```

Run: `sh ./gradlew demo --offline -q`
Expected: 出力の `total += result;` の次の行に、同じインデントで `System.out.println(total);` がある。ほかは今までの出力と同じ。

- [ ] **Step 5: `README.md` を直す**

- 「ノードで探して書き換える」の節の前に、節「構文をクラスで扱う」を足す。中身:
  1. 冒頭の例（下のコード）。
  2. 探す・たどる: `src.ast()`、`src.find(クラス)` / `find(クラス, 条件)`、`find`、`parent()`、`children()`、`enclosing(クラス)`、`text()`、`line()`、`node()`。
     `find` は出てくる順で、同じ位置から始まるものは外側が先（`a.b().c()` なら `c` の呼び出しが先）。
  3. クラスの表（式、文、宣言、そのほかの 4 行。クラス名を並べ、細かいメソッドは設計メモを指す）。
  4. 書き換え: `replace`、`replaceWith`（かっこの決まり）、`remove`、`insertBefore` / `insertAfter`、`Block.insertAtStart` / `insertAtEnd`、種類ごとの編集。
     できない操作は `UnsupportedOperationException`（設計メモ「止める場面」の表を短く）。
     入れ子の同じ呼び出しを 1 回で置き換えると外側だけが置き換わる（`wrap(wrap(a))` は `wrap(a)`）ので、残っている間は読み直して繰り返す。
  5. 行き来: `node.ast()`、`call.ast()`、`method.ast()`、`field.ast()`、`edit()`、`node()`。型の解決には `r.target(call)`、`r.typeOf(expression)` などにそのまま渡せる。
  6. 構文の木で表せない所（設計メモの 6 つを 1 行ずつ）。
- 「ビルドと実行」のテストの並びと表に `astTests` を足す。「構成」に `AstTests.java` と `src/test/resources/ast/AllSyntax.java` を足す。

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

- [ ] **Step 6: 通ることを確かめる** — Run: `sh ./gradlew build --offline -q`、Expected: 4 つとも `ALL PASSED`。
- [ ] **Step 7: コミット**

```bash
git add README.md src/main/java/jedit src/test/java/jedit
git commit -m "feat: 既存の API・型の解決との行き来と、文書の追加"
```
