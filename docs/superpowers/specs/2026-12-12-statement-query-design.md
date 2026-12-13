# if / while / for の絞り込みと削除 設計メモ

## 目的

不要なコードを取り除く。条件に合う `if` 文・`while` 文・`for` 文を選び、`else` も中身も含めて文ごと消す。
選ぶ条件は、かっこの中（条件式）と、必要なときだけブロックの中身。

## やらないこと

- 枠だけ外して中身を残すこと、`else` 側だけを残すこと。常にまるごと消す。
- 消した結果、空になった外側の文やメソッドの片付け。
- 使われていないコードの検出（参照の解析）。
- `do { } while (...)`、`switch`、`try` などほかの文の専用の口。それらは今の `findAll` で探す。

## 作り方

検討した 3 案:

- A. Java のコードの形でパターンを書く（`"if (DEBUG)"`、`$_` で任意の式）。見たまま書けるが、パターンの文法を新しく決めることになる。
- B. 種類ごとの口に、条件を文字列や正規表現で渡す。**採用。**
- C. 何も足さず、条件を毎回自分で書く。

## API（パッケージ `jedit`）

```java
src.ifs().condition("DEBUG").remove();                      // if (DEBUG) ... をすべて消す
src.whiles().conditionMatches("retry<\\d+").remove();       // 正規表現
src.fors().condition("int i = 0; i < 10; i++").remove();
src.ifs().condition("log.isDebugEnabled()").body("log.debug(msg);").remove();   // 中身も指定

m.ifs().condition("DEBUG").remove();                        // このメソッドの中だけ
List<Node> found = src.ifs().conditionMatches(".*==null").list();   // 消さずに一覧だけ
```

入口（`JavaSource`、`MethodEdit`、`Node` に同じ 3 つ）:

- `ifs()` — `if` 文。`else if` の `if` も 1 つとして数える。
- `whiles()` — `while` 文（`do-while` は含まない）。
- `fors()` — `for` 文（拡張 for 文を含む）。

絞り込み（`StatementQuery`。呼ぶたびに条件を足した新しいものを返す。複数つなげたら、すべてに合うものだけ）:

- `condition(String code)` — かっこの中が code と同じ。`for` は、かっこの中の全体（`int i = 0; i < n; i++` や `String s : list`）。
- `conditionMatches(String regex)` — かっこの中の全体が正規表現に一致。
- `body(String code)` — 中身が code と同じ。本体がブロックなら `{ }` の内側と比べる（code 側に `{ }` を付けても同じ）。
  `if` の `else` 側は見ない。
- `bodyMatches(String regex)` — 中身の全体が正規表現に一致。
- `where(Predicate<Node> condition)` — 自分で書いた条件（型の解決で絞るときなど）。

結果:

- `list()` — 合った文の `Node` を、出てくる順に。
- `count()` — 合った個数。
- `remove()` — 合った文をすべて消し、合った個数を返す。

## 決まり

- **比べ方**: 空白・改行・コメントを取り除いた記述どうしで比べる。code 側の空白も取り除く。
  `condition("i<10")` と `condition("i < 10")` は同じ。正規表現も、空白を取り除いた記述に対して当てる
  （`"retry < \\d+"` ではなく `"retry<\\d+"` と書く）。文字列の中の空白も取り除かれる。
- **まるごと消す**: `if` は `else` 側も一緒に消す。その行にほかに何もなければ行ごと消す。上の行のコメントは残す。
- **`else if` を消すとき**: 直前の `else` も一緒に消す。`if (a) {A} else if (b) {B} else {C}` で `b` の `if` を消すと
  `if (a) {A}` になる（`b` の `if` に付いている `else {C}` も、その `if` の一部として消える）。
- **波かっこなしの本体を消すとき**: `for (...) if (DEBUG) x();` のように、消す文がほかの文の本体そのものなら、`{}` に置き換える。
- 上の 2 つは `Node.remove()` の決まりとして入れる（`StatementQuery.remove()` は、合った `Node` に `remove()` を呼ぶだけ）。
- 合った文が入れ子になっていたら、外側が消える（内側も一緒に消えるので結果は同じ）。
- 編集は記録するだけで、`src.text()` でまとめて適用する。結果を再解析し、構文エラーなら `RewriteException`。

## 確かめ方

`EditTests` に追加: `if` / `while` / `for` それぞれの条件での一致と不一致、空白・改行・コメントの違い、正規表現、
中身の指定（ブロックあり・なし）、`else` 付き、`else if` の途中と最後、波かっこなしの本体、入れ子、メソッドの中だけ、
`do-while` を拾わないこと、`where`、`list` / `count`、ほかの編集との併用。
実ファイルでは、すべての `if` / `while` / `for` を 1 つずつ消して、結果が Java として読めることを確かめる。
