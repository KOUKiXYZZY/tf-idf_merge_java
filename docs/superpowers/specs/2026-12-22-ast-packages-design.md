# 構文のクラスをパッケージに分ける — 設計メモ

2026-12-22

## 目的

`jedit` パッケージの直下に 90 個のクラスが並んでいて、目当てのクラスを探しにくい。
構文のクラス（[2026-12-15 の設計メモ](2026-12-15-ast-classes-design.md) で足したもの）を、種類ごとのパッケージに分ける。

- **やること**: クラスの置き場所（パッケージ）を変える。それに必要なだけ、メンバーの公開範囲を広げる。文書を合わせる。
- **やらないこと**: 動きを変えること。クラス名・メソッド名を変えること。前からある編集 API（`JavaSource`、`Node`、`CallEdit` など）を動かすこと。
- **失敗とみなすこと**: 書き換えの結果が 1 文字でも変わる。既存のテストの期待を書き換える。前からある API の import が変わる。

## 分け方

| パッケージ | 中身 | 数 |
|---|---|---|
| `jedit` | 前からある編集 API と内部の部品。**動かさない** | 15 |
| `jedit.ast` | 土台と、ファイルの先頭・共通の部品 | 11 |
| `jedit.ast.expr` | 式 | 25 |
| `jedit.ast.stmt` | 文 | 25 |
| `jedit.ast.decl` | 宣言 | 14 |

クラスの割り当て（README の「構文をクラスで扱う」の表と同じ分類）:

- **`jedit`**: `JavaSource`、`Node`、`CallEdit`、`MethodEdit`、`FieldEdit`、`Declaration`、`StatementQuery`、`JavaSyntaxException`、`RewriteException`、
  内部の部品の `Declarations`、`Rewriter`、`Layout`、`CommaList`、`Compat`、`BlockInserts`
- **`jedit.ast`**: `AstNode`、`CompilationUnit`、`PackageDecl`、`ImportDecl`、`Type`、`TypeParameter`、`Annotation`、`Parameter`、`Variable`、
  内部の部品の `Ast`、`AstParts`
- **`jedit.ast.expr`**: `Expression`、`MethodCall`、`ConstructorCall`、`ObjectCreation`、`ArrayCreation`、`ArrayInitializer`、`Name`、`FieldAccess`、`This`、`Super`、
  `Literal`、`ClassLiteral`、`Parenthesized`、`ArrayAccess`、`Unary`、`Binary`、`Assignment`、`InstanceOf`、`Conditional`、`Cast`、`Lambda`、`MethodReference`、
  `SwitchExpression`、部品の `MatchPattern`、内部の部品の `AstExpressions`
- **`jedit.ast.stmt`**: `Statement`、`Block`、`LocalVariable`、`LocalTypeStatement`、`ExpressionStatement`、`If`、`For`、`ForEach`、`While`、`DoWhile`、`Try`、`Switch`、
  `Synchronized`、`Return`、`Throw`、`Yield`、`Break`、`Continue`、`Assert`、`Labeled`、`Empty`、部品の `CatchClause`、`Resource`、`SwitchCase`、
  内部の部品の `AstStatements`
- **`jedit.ast.decl`**: `Decl`、`TypeDecl`、`ClassDecl`、`InterfaceDecl`、`EnumDecl`、`RecordDecl`、`AnnotationDecl`、`MethodDecl`、`ConstructorDecl`、`FieldDecl`、
  `Initializer`、`EnumConstant`、`AnnotationMember`、内部の部品の `AstDeclarations`

`PackageDecl` と `ImportDecl` は名前に `Decl` が付くが、`Decl` を継承していない（修飾子も名前も持たない）ので、`CompilationUnit` と同じ `jedit.ast` に置く。

使う側の import はこう変わる。

```java
import jedit.JavaSource;               // 変わらない
import jedit.CallEdit;                 // 変わらない
import jedit.ast.expr.MethodCall;      // 前は jedit.MethodCall
import jedit.ast.stmt.If;              // 前は jedit.If
import jedit.ast.decl.MethodDecl;      // 前は jedit.MethodDecl
import jedit.ast.Type;                 // 前は jedit.Type
```

## 検討した案

| 案 | 分け方 | 良い点 | 引き換え |
|---|---|---|---|
| A | `jedit`（15）と `jedit.ast`（75）の 2 つ | 公開範囲を広げるメンバーが少ない（約 20 個） | `ast` に 75 個が並んだままで、分類にならない |
| **B（採用）** | `ast` の下を式・文・宣言にも分ける | README の表と同じ分類で探せる | 広げるメンバーが約 40 個。import が種類ごとになる |
| C | 何もしない | 変更なし | 探しにくいまま |

B を選んだ理由: 目的は「分類」で、A では 75 個の一覧が残る。数は、作業用のコピーで実際に移してコンパイルして数えた。

## 公開範囲の決まり

Java には「このパッケージにだけ見せる」仕組みがないので、パッケージをまたいで使うメンバーは外に開くしかない。次の決まりで、必要な分だけ開く。

1. **コンパイルが通るのに必要なものだけ**開く。使われていないものは開かない。
2. 自分自身（`this`）のメンバーを子クラスから使うだけなら `protected`。それ以外は `public`。
3. `public` にした内部用のメンバーとクラスには、Javadoc の 1 行目に「内部用。」と書く。
4. 構文のクラスのコンストラクタは、同じパッケージの `Ast〜s`（`AstExpressions` など）からしか呼ばないなら、今のままパッケージ内だけにする。
   別のパッケージから作っている所は、作る場所を正しいパッケージの `Ast〜s` に移せるなら移す。移せないなら `public` にして「内部用。」と書く。
5. 処理の中身は変えない。変えてよいのは、`package` 文、import、修飾子（`public` / `protected`）、Javadoc の「内部用。」、
   それと 4. の「作る場所の移動」だけ。

2026-12-15 の設計メモの「新しいクラスはすべてパッケージ `jedit` の `public` クラスで、コンストラクタはパッケージ内だけ」は、
この設計メモの分け方と上の決まりに置き換わる。「公開メソッドに文法の型を出さない。出口は `node()` だけ」は、
利用者向けのメソッドについてはそのまま。「内部用。」のメンバーはこの決まりの対象外とする。

## テストと文書

- テストのクラスは今の場所のまま（`jedit.AstTests` など）。変えるのは import と、公開範囲が変わったことで必要になる書き方だけ。
  テストの名前、期待、件数は変えない（astTests 829、editTests 548、mergeTests 153、resolveTests 235）。
- `README.md`: 「構文をクラスで扱う」の節にパッケージの表と import の例を足す。「構成」の節を合わせる。
- 2026-12-15 の設計メモ: パッケージについて書いた所に、この設計メモへの案内を足す。
- `package-info.java` は足さない（`EditTests` はソースのファイルをすべて読むので、件数が変わる）。

## 実装する人に任せること

- 開くメンバーの具体的な一覧（コンパイラが教えてくれる）。
- `protected` で足りるか `public` が要るかの、1 つずつの判断（上の決まり 2. に従う）。
