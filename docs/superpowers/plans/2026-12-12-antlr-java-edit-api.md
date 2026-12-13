# ANTLR Java 編集 API 実装計画

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** ANTLR で Java を解析し、メソッドと呼び出しの書き換え（名前・引数・本体）を、他の記述を変えずに行うライブラリを作る。

**Architecture:** `JavaSource` がトークン列・パース木・編集オブジェクトの一覧を持つ。各編集オブジェクト（`MethodEdit` など）は操作を記録するだけで、`JavaSource.text()` が新しい `TokenStreamRewriter` に全操作を流して文字列を得る。得た文字列は解析し直して検証する。

**Tech Stack:** Java 21、ANTLR 4.13.2（`lib/antlr-4.13.2-complete.jar`）、grammars-v4 の Java 文法、PowerShell のビルドスクリプト。

**Spec:** `docs/superpowers/specs/2026-12-12-antlr-java-edit-api-design.md`

## Global Constraints

- JDK は `C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot\bin` の `java` / `javac` をフルパスで呼ぶ（`java` コマンドは Java 8）。
- `grammar/*.g4` は変更しない。文法が要求する基底クラス `JavaParserBase`（述語 `IsNotIdentifierAssign`、`DoLastRecordComponent`）は自前で書く。
- 追加の依存は入れない。テストは `jedit.EditTests` の `main`（失敗があれば終了コード 1）。
- 生成パーサのパッケージは `jedit.parser`、ライブラリは `jedit`、サンプルは `jedit.demo`。
- 書き換えは挿入と削除の細かい操作だけで行い、広い範囲の置換で内側の編集を潰さない（`replaceBody` を除く）。
- git リポジトリではないので、コミットの手順はない。

## Review Focus

1. 入れ子の呼び出し `calc(calc(1, 2), 3)` で内側と外側の両方を編集しても、両方が反映される。
2. 引数の隣にコメントがある `f(a /* x */, b)` で、消す引数以外のコメントが残る。
3. 複数行の引数リストに追加したとき、区切りが既存の「カンマ＋改行＋インデント」に合う。
4. CRLF のファイルに文を挿入しても、改行が CRLF のまま。
5. 要素の中のカンマ（`Map<String, Integer> m`、ラムダ `(a, b) -> a`）を区切りと間違えない。

各項目のテストは、下の該当タスクに入れてある。

---

### Task 1: ビルドと往復

**Files:** `build.ps1`、`test.ps1`、`src/main/java/jedit/parser/JavaParserBase.java`、`src/main/java/jedit/JavaSource.java`、`src/main/java/jedit/JavaSyntaxException.java`、`src/test/java/jedit/EditTests.java`、`samples/Calc.java`

**Produces:**
- `static JavaSource JavaSource.parse(String source)`、`static JavaSource JavaSource.parse(Path file)`（UTF-8）
- `String JavaSource.text()`
- `JavaSyntaxException extends RuntimeException`（メッセージに `行:列`）
- `build.ps1`: パーサを `build/gen` に生成し、全ソースを `build/classes` にコンパイル。`test.ps1`: ビルドして `jedit.EditTests` を実行。

- [ ] テスト: コメント・タブ・CRLF・空行を含む文字列と `samples/Calc.java` で `parse(s).text().equals(s)`。`parse("class A { void f( }")` が `JavaSyntaxException`。
- [ ] 失敗を確認 → 実装 → `./test.ps1` が `ALL PASSED`。

### Task 2: カンマ区切りリストと呼び出し

**Files:** `src/main/java/jedit/CommaList.java`（パッケージ内部）、`src/main/java/jedit/CallEdit.java`、`JavaSource.java`

**Produces:**
- `List<CallEdit> JavaSource.calls(String name)`、`List<CallEdit> JavaSource.creations(String className)`
- `CallEdit`: `String name()`、`int argumentCount()`、`String enclosingClassName()`、`String text()`、`CallEdit rename(String)`、`CallEdit addArgument(int index, String code)`、`CallEdit removeArgument(int index)`
- `CommaList(tokens, openParenIndex, closeParenIndex, 要素の開始・終了トークン位置)`: `size()`、`add(int, String)`、`remove(int)`、`apply(TokenStreamRewriter)`

**CommaList.apply の規則**（位置はすべて元の並び基準）:
- 残る要素 = 削除されていない元の要素。区切り `sep` = `","` + 最初のカンマの直後の空白（要素が 2 つ以上あり、そこがコメントを含まないとき）。それ以外は `", "`。
- 削除: 先頭から連続して消える要素は、最初に残る要素の直前までを 1 回で消す。残る要素がなければ、最初の要素から最後の要素までを消す。それ以外の消える要素 `i` は、直前のカンマから要素の終わりまでを消す。
- 追加: 同じ「すき間」（前後の残る要素が同じ）に入るものは 1 つの文字列にまとめる（位置順、同じ位置なら呼んだ順）。前に残る要素があれば、その終わりの直後に `sep + 連結`。なければ、次に残る要素の直前に `連結 + sep`。残る要素が 1 つもなければ、開き括弧の直後に `", "` で連結したもの。

- [ ] テスト（期待値は完全一致）:
  - `f(a, b, c)`: 0 を削除 → `f(b, c)`、1 → `f(a, c)`、2 → `f(a, b)`、全部 → `f()`
  - `f()` に追加 → `f(x)`、`f(a)` の 0 に追加 → `f(x, a)`、1 に追加 → `f(a, x)`
  - `f(a, b)`: `addArgument(1,"x")` と `removeArgument(0)` → `f(x, b)`
  - `f(a,b)` の 1 に追加 → `f(a,x,b)`（区切りを既存に合わせる）
  - 複数行 `f(\n    a,\n    b\n)` の末尾に追加 → `f(\n    a,\n    b,\n    x\n)`
  - `f(a /* x */, b)` の 1 を削除 → `f(a /* x */)`
  - `calc(calc(1, 2), 3)`: 全呼び出しに `addArgument(末尾, "0")` → `calc(calc(1, 2, 0), 3, 0)`
  - `f((a, b) -> a, m)` の 1 を削除 → `f((a, b) -> a)`
  - `o.calc(1).calc(2)` の `rename("g")` → `o.g(1).g(2)`
  - `new Foo(1, 2)` を `creations("Foo")` で 0 削除 → `new Foo(2)`
  - 範囲外の位置は `IndexOutOfBoundsException`

### Task 3: メソッド宣言とコンストラクタの引数・名前

**Files:** `src/main/java/jedit/MethodEdit.java`、`JavaSource.java`

**Produces:**
- `List<MethodEdit> JavaSource.methods(String name)`、`List<MethodEdit> JavaSource.constructors(String className)`
- `MethodEdit`: `String name()`、`int parameterCount()`、`String enclosingClassName()`、`String text()`、`boolean hasBody()`、`MethodEdit rename(String)`、`MethodEdit addParameter(int, String)`、`MethodEdit removeParameter(int)`
- 対象の規則: `methodDeclaration`、`interfaceCommonBodyDeclaration`、`constructorDeclaration`。仮引数は `formalParameters` 配下の `receiverParameter` / `formalParameter` を出現順に集める。

- [ ] テスト: `int calc(int a, int b)` → 名前変更・追加・削除。`void f(Map<String, Integer> m, int x)` の 1 を削除 → `void f(Map<String, Integer> m)`。インターフェースのメソッド `int calc(int a);` に追加。可変長 `void f(int a, String... xs)` の 0 を削除 → `void f(String... xs)`。`constructors("Foo")` で追加。`enclosingClassName()` と `parameterCount()` による絞り込み。

### Task 4: 本体の編集とメソッドの削除

**Files:** `MethodEdit.java`、`src/main/java/jedit/Layout.java`（インデントと改行コードの判定、パッケージ内部）

**Produces:** `MethodEdit insertAtStart(String)`、`insertAtEnd(String)`、`replaceBody(String)`、`void remove()`

**規則:**
- 文がある本体: 先頭の文と同じ行頭の空白をインデントとする。先頭の文が `{` と同じ行にあるときは、空白 1 つで区切って同じ行に入れる。
- 空の本体: `{` のある行のインデント＋1 段。1 段は、そのインデントがタブを含めばタブ、そうでなければファイル内の行頭空白の最小幅（なければ空白 4 つ）。`{` と `}` の間に改行がなければ、`}` を新しい行に置く。
- 複数行の断片は、2 行目以降にもインデントを足す。改行コードは、ファイルに `\r\n` があれば `\r\n`。
- `remove()`: 修飾子を含む宣言全体（`classBodyDeclaration` / `interfaceBodyDeclaration`）を消す。直前の隠しトークンは、最初の改行を含む空白から後ろを一緒に消す（前の行の末尾コメントは残す）。
- `replaceBody` と `insertAt*` の併用、本体のないメソッドへの本体操作は `IllegalStateException`。

- [ ] テスト: 文のある本体の先頭・末尾への挿入、1 行の本体 `{ return 1; }`、空の本体 `{}` と `{\n    }`、タブのインデント、CRLF、複数行の断片、`replaceBody`、Javadoc つきメソッドの `remove()`（前のフィールドの行末コメントが残る）、併用時の例外。

### Task 5: 出力の検証とサンプル

**Files:** `JavaSource.java`、`src/main/java/jedit/RewriteException.java`、`src/main/java/jedit/demo/Demo.java`、`run-demo.ps1`、`README.md`

**Produces:** `RewriteException extends RuntimeException`。`text()` は、編集があるとき出力を解析し直し、構文エラーなら `RewriteException`（行:列つき）を投げる。

- [ ] テスト: `addParameter(0, "int")`（名前がない断片）で `text()` が `RewriteException`。正しい編集では投げない。
- [ ] `Demo`: `samples/Calc.java` に設計メモの例の書き換えをかけて、結果を標準出力に出す。`./run-demo.ps1` で実行し、変更箇所以外が元と同じことを目で確かめる。
- [ ] `README.md`: ビルド・テスト・使い方・制限（型は見ない）を短く書く。
