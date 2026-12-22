# 構文のクラスをパッケージに分ける Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `jedit` 直下の構文のクラス 75 個を、`jedit.ast`、`jedit.ast.expr`、`jedit.ast.stmt`、`jedit.ast.decl` に移す。動きは変えない。

**Architecture:** ファイルを `git mv` で移し、`package` 文と import を直す。パッケージをまたぐことで見えなくなったメンバーだけ、公開範囲を広げる。
処理の中身には触らない。前からある編集 API（`jedit` の 15 個）は動かさない。

**Tech Stack:** Java 8 の文法と API、Gradle 8.14.3（`sh ./gradlew <タスク> --offline -q`）、ANTLR 4.9.3、Lombok。

**Spec:** `docs/superpowers/specs/2026-12-22-ast-packages-design.md`

## Global Constraints

- 処理の中身を変えない。変えてよいのは、`package` 文、import、修飾子（`public` / `protected`）、Javadoc の「内部用。」、
  それと「別のパッケージから作っている構文のクラスを、正しいパッケージの `Ast〜s` で作るように移す」ことだけ。
- 前からある編集 API は動かさない: `JavaSource`、`Node`、`CallEdit`、`MethodEdit`、`FieldEdit`、`Declaration`、`StatementQuery`、`JavaSyntaxException`、
  `RewriteException`、`Declarations`、`Rewriter`、`Layout`、`CommaList`、`Compat`、`BlockInserts` は `jedit` のまま。
- クラス名・メソッド名は変えない。
- 公開範囲は、コンパイルが通るのに必要なものだけ広げる。自分自身（`this`）のメンバーを子クラスから使うだけなら `protected`、それ以外は `public`。
  `public` にした内部用のメンバーとクラスには、Javadoc の 1 行目に「内部用。」と書く。
- 構文のクラスのコンストラクタは、同じパッケージからしか呼ばないなら今のまま（パッケージ内だけ）。
- テストの名前、期待、件数は変えない: astTests 829、editTests 548、mergeTests 153、resolveTests 235。テストのクラスの場所も変えない。
- `package-info.java` などの新しい `.java` ファイルは足さない（`EditTests` の件数が変わる）。
- ソースは Java 8 の文法と API だけ。依存する jar は増やさない。`grammar/*.g4` と `src/generated` は変えない。
- import は今の書き方に合わせる: 1 クラスずつ書き、`java.*`、空行、`org.*`、空行、`jedit.*` の順で、まとまりの中は名前の順。
- コメントと文書は日本語。

## Review Focus

設計メモが暗に求めているが、既存のテストだけでは確かめられないこと。かっこ内の手順で確かめる。

1. 移す途中で処理の中身が変わっていないこと（Task 1 Step 7 の差分の絞り込み）。
2. 必要以上に公開範囲を広げていないこと: `public` にしたものが、実際に別のパッケージから使われていること（Task 1 Step 7 の一覧）。
3. 前からある API だけを使うコードが、そのままコンパイルできること: テストとデモで、`jedit` に残したクラスの import が 1 行も変わっていないこと（Task 1 Step 7）。
4. Java 8 の API だけでコンパイルできること（Task 1 Step 6 の `--release 8`）。
5. デモの出力が 1 文字も変わらないこと（Task 1 Step 6）。

---

### Task 1: クラスを移して、公開範囲を合わせる

**Files:**
- Move: `src/main/java/jedit/` の 75 ファイル → `src/main/java/jedit/ast/`（11）、`ast/expr/`（25）、`ast/stmt/`（25）、`ast/decl/`（14）。割り当ては Step 2 のとおり。
- Modify: `jedit` に残る 15 ファイルのうち構文のクラスを使うもの、`src/main/java/jedit/demo/Demo.java`、`src/main/java/jedit/resolve/Resolution.java`、
  `src/test/java/jedit/AstTests.java`、`src/test/java/jedit/resolve/ResolveTests.java`（import だけ）
- Test: 既存の 4 つのテスト（変えるのは import と、公開範囲が変わって必要になる書き方だけ）

**Interfaces:**
- Consumes: なし。
- Produces: 設計メモ「分け方」のパッケージ。クラス名とメソッドは今のまま。

- [ ] **Step 1: 基準を記録する**

```bash
sh ./gradlew build --offline -q 2>&1 | grep -v "^Picked up"      # 829 / 548 / 153 / 235、4 つとも ALL PASSED
sh ./gradlew demo --offline -q 2>&1 | grep -v "^Picked up" > <scratch>/demo-before.txt
```

- [ ] **Step 2: ファイルを移す**

```bash
cd src/main/java/jedit && mkdir -p ast/expr ast/stmt ast/decl
ROOT="AstNode Ast AstParts CompilationUnit PackageDecl ImportDecl Type TypeParameter Annotation Parameter Variable"
EXPR="Expression AstExpressions MatchPattern MethodCall ConstructorCall ObjectCreation ArrayCreation ArrayInitializer Name FieldAccess This Super Literal ClassLiteral Parenthesized ArrayAccess Unary Binary Assignment InstanceOf Conditional Cast Lambda MethodReference SwitchExpression"
STMT="Statement AstStatements CatchClause Resource SwitchCase Block LocalVariable LocalTypeStatement ExpressionStatement If For ForEach While DoWhile Try Switch Synchronized Return Throw Yield Break Continue Assert Labeled Empty"
DECL="Decl AstDeclarations TypeDecl ClassDecl InterfaceDecl EnumDecl RecordDecl AnnotationDecl MethodDecl ConstructorDecl FieldDecl Initializer EnumConstant AnnotationMember"
for n in $ROOT; do git mv $n.java ast/; done
for n in $EXPR; do git mv $n.java ast/expr/; done
for n in $STMT; do git mv $n.java ast/stmt/; done
for n in $DECL; do git mv $n.java ast/decl/; done
```

Expected: `jedit` 直下に 15、`ast` に 11、`ast/expr` に 25、`ast/stmt` に 25、`ast/decl` に 14。

- [ ] **Step 3: `package` 文と、完全修飾名を直す**

移した各ファイルの `package jedit;` を新しいパッケージに変える。リポジトリの `src` 全体で、移したクラスの完全修飾名
（`jedit.MethodCall` のような書き方。import と、コードの中の両方）を新しい名前に変える。`jedit.ast.` や `jedit.parser.` で始まるものには触らない。

- [ ] **Step 4: import を足す**

コンパイルして、`cannot find symbol ... class X`（X が `jedit` の 90 クラスのどれか）が出たファイルに、その 1 クラスの import を足す。出なくなるまで繰り返す。
本体（`src/main/java`）を先に、次にテスト（`src/test/java`）。import の書き方は Global Constraints のとおり。

- [ ] **Step 5: 公開範囲を広げる**

コンパイルして、`is not public in ...; cannot be accessed from outside package`、`has protected access`、`is not public` のエラーが出たメンバーを、
Global Constraints の決まりで広げる。出なくなるまで繰り返す。

- 別のパッケージから `new` されている構文のクラス（作業用のコピーで見えたのは `MatchPattern`、`PackageDecl`、`ImportDecl`）は、
  まず「作る所を正しいパッケージの `Ast〜s` に移せるか」を見る。`Ast.create` が試す順（`AstExpressions`、`AstParts`、`AstStatements`、`AstDeclarations`）で
  結果が変わらないこと（同じ種類のノードを 2 か所で扱っていないこと）を確かめてから移す。移せなければコンストラクタを `public` にして「内部用。」と書く。
- `AstNode` の `source`、`context` など、子クラスが自分自身のものを読むだけのメンバーは `protected`。
  ほかのオブジェクトのもの（`other.context` など）を読んでいる所は、すでにある公開のメソッド（`node().context()` など）で同じ値が取れるならそれに書き換えず、
  メンバーを `public`（内部用）にする（書き換えは「処理の中身」に当たるため）。

- [ ] **Step 6: 通ることを確かめる**

```bash
sh ./gradlew build --offline -q 2>&1 | grep -v "^Picked up"
```

Expected: `829 passed, 0 failed`、`548 passed, 0 failed`、`153 passed, 0 failed`、`235 passed, 0 failed`、4 つとも `ALL PASSED`、終了コード 0。

```bash
sh ./gradlew demo --offline -q 2>&1 | grep -v "^Picked up" | diff <scratch>/demo-before.txt -
```

Expected: 差分なし。

```bash
find src/main/java src/generated/java -name '*.java' > <scratch>/main.txt
javac --release 8 -encoding UTF-8 -Xlint:-options -proc:full -cp "$(ls lib/*.jar | tr '\n' ':')" \
      -processorpath lib/lombok-1.18.34.jar -d <scratch>/rel8 @<scratch>/main.txt
```

Expected: エラーなし（終了コード 0）。

- [ ] **Step 7: 変えてよいものだけが変わったことを確かめる**

```bash
git add -A src
git diff --cached -M --stat | tail -1                         # 75 個が rename として出ること
git diff --cached -M -- src | grep '^[-+]' | grep -v '^[-+][-+]' \
  | grep -vE '^[-+]\s*(package jedit[a-z.]*;|import [a-zA-Z0-9_.]+;)?\s*$' > <scratch>/residual.txt
```

`residual.txt` に残る行を全部読む。残ってよいのは、(a) 修飾子だけが変わった行、(b) 「内部用。」の Javadoc、(c) Step 5 で移した「作る所」、
(d) テストやほかのパッケージのコードの中の完全修飾名の書き換え、の 4 種類だけ。それ以外が 1 行でもあれば、元に戻して直す。

広げたメンバーの一覧を作る（`residual.txt` の (a) から）。1 つずつ、別のパッケージから使っている所が実際にあることを `grep` で確かめる。
使われていないものは元の公開範囲に戻す。

`jedit` に残したクラスの import が変わっていないこと:

```bash
git diff --cached -- src | grep -E '^[-+]import jedit\.(JavaSource|Node|CallEdit|MethodEdit|FieldEdit|Declaration|StatementQuery|JavaSyntaxException|RewriteException|Compat);' | grep '^-'
```

Expected: 出力なし（消えた import がない）。

- [ ] **Step 8: コミット**

```bash
git commit -m "refactor: 構文のクラスを jedit.ast 以下のパッケージに分ける"
```

### Task 2: 文書を合わせる

**Files:**
- Modify: `README.md`、`docs/superpowers/specs/2026-12-15-ast-classes-design.md`

- [ ] **Step 1: `README.md` の「構文をクラスで扱う」の節に、パッケージの説明を足す**

節の冒頭の例の前に、次の内容を足す（文は README のほかの所と同じ書き方に合わせる）。

| パッケージ | 中身 |
|---|---|
| `jedit` | `JavaSource`、`Node`、`CallEdit`、`MethodEdit`、`FieldEdit` など、前からある編集 API |
| `jedit.ast` | `AstNode`、`CompilationUnit`、`PackageDecl`、`ImportDecl`、`Type`、`TypeParameter`、`Annotation`、`Parameter`、`Variable` |
| `jedit.ast.expr` | 式（`Expression` とその子、`MatchPattern`） |
| `jedit.ast.stmt` | 文（`Statement` とその子、`CatchClause`、`Resource`、`SwitchCase`） |
| `jedit.ast.decl` | 宣言（`Decl`、`TypeDecl` とその子、`EnumConstant`、`AnnotationMember`） |

```java
import jedit.JavaSource;
import jedit.ast.expr.Expression;
import jedit.ast.expr.MethodCall;
import jedit.ast.stmt.If;
```

- 同じ節のクラスの表の 4 行に、それぞれのパッケージ名を書く（「そのほか」の行は `jedit.ast`。`MatchPattern` は `jedit.ast.expr`、
  `CatchClause`・`Resource`・`SwitchCase` は `jedit.ast.stmt`）。
- 「補完に『内部用。』と書かれたメソッドが出るが、ライブラリの中で使うもので、利用者が呼ぶものではない」と 1 行書く。
- 節の中のコード例で、移したクラスを完全修飾名や import で書いている所があれば、新しい名前に直す。

- [ ] **Step 2: `README.md` の「構成」の節を合わせる**

`src/main/java/jedit/` の説明に、`ast/`、`ast/expr/`、`ast/stmt/`、`ast/decl/` の 4 行を足す。

- [ ] **Step 3: 2026-12-15 の設計メモに案内を足す**

冒頭（タイトルと日付の下）に 1 段落: 「パッケージの分け方と公開範囲の決まりは、2026-12-22 の設計メモ（リンク）で変えた。
このメモの『すべてパッケージ `jedit` に置く』『コンストラクタはパッケージ内だけ』は、そちらに置き換わっている。」
本文のほかの所は書き換えない。

- [ ] **Step 4: 確かめる**

```bash
grep -n "jedit\.\(MethodCall\|If\|MethodDecl\|Expression\|Statement\|AstNode\)\b" README.md      # 古い完全修飾名が残っていないこと（出力なし）
sh ./gradlew build --offline -q 2>&1 | grep -v "^Picked up"                                       # 件数は Task 1 と同じ
```

- [ ] **Step 5: コミット**

```bash
git add README.md docs/superpowers/specs/2026-12-15-ast-classes-design.md
git commit -m "docs: パッケージの分け方を README と設計メモに反映"
```
