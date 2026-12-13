# ノード API 設計メモ

## 目的

「このメソッド定義のこの処理」のように、構文木の中を自由に探し、見つけた所をその場で書き換えられるようにする。
JavaParser ライブラリのように、ノードを種類で探し、親子をたどり、置き換える・消す・前後に足す。
触っていない所は、これまでどおり元の記述のまま残す。

## やらないこと

- `IfStmt` や `AssignExpr` のような、種類ごとの整ったクラス。ノードの種類は ANTLR の文法の型
  （`JavaParser.StatementContext` など）をそのまま使う。
- コンマ区切りの並びの要素（実引数、仮引数）を消すときのコンマの始末。それは `CallEdit` / `MethodEdit` を使う。
- 書き換えた結果の意味の検査（型が合うかなど）。構文として読めるかだけを確かめる。
- 既存の `calls()` / `methods()` / `fields()` / `copy()` の変更。そのまま併用できる。

## 作り方

検討した 2 案:

- 1. ANTLR の上に、どのノードにも使える汎用の口を 1 つ足す。記述の保持と型の解決をそのまま活かせる。**採用。**
- 2. JavaParser ライブラリに乗り換える。整った型が揃うが、記述を保つ保証が弱くなり、作ったものを使わなくなる。

## API（パッケージ `jedit`）

```java
MethodEdit m = src.methods("execute").get(0);

for (Node s : m.statements()) {                       // 本体の文すべて（入れ子のブロックの中も）
    if (s.text().startsWith("total =")) {
        s.replace("total = a - b;");
        s.insertBefore("log(a);");
    }
}
for (Node n : m.findAll(JavaParser.ExpressionContext.class, x -> x.text().equals("a + b"))) {
    n.replace("a - b");
}
```

探す:

- `JavaSource.findAll(Class<? extends ParserRuleContext> kind)` / `findAll(kind, Predicate<Node>)` — ファイル全体から、出てくる順に。
- `JavaSource.node(ParserRuleContext)` — 構文木のノードを `Node` にする（型の解決の結果などから戻るとき）。
- `MethodEdit.node()`、`CallEdit.node()`、`FieldEdit.node()` — 既存の編集対象から `Node` へ。
- `MethodEdit.findAll(...)`、`MethodEdit.statements()` — そのメソッドの中だけ。
- `Node` — `context()`、`is(kind)`、`text()`、`line()`、`parent()`、`children()`、`ancestor(kind)`、
  `findAll(kind)`、`findAll(kind, 条件)`、`statements()`。
  - `findAll` は自分自身を含まず、子孫を出てくる順に返す。
  - `statements()` は子孫の `BlockStatementContext`（ブロックの中の文と、ローカル変数の宣言）を返す。
  - `text()` は元の記述（空白とコメントを含む）。
  - 同じノードには常に同じ `Node` オブジェクトを返す。

書き換える:

- `replace(String code)` — ノードの記述を code に置き換える。複数行の code は、2 行目以降をノードの行のインデントに合わせる。
  ただし code の最後の行がすでにそのインデント以上に字下げされているなら、`text()` を加工したものとみなしてそのまま使う（実装時に決めた）。
- `remove()` — ノードを消す。その行にほかに何もなければ行ごと消す（行末のコメントが続いていれば、それは残す）。
- `insertBefore(String code)` / `insertAfter(String code)` — ノードが行の先頭にあるなら、同じインデントの新しい行として入れる。
  行の途中にあるなら、空白 1 つを挟んで同じ行に入れる。同じ所に複数回入れたら、呼んだ順に並ぶ。

## 決まり

- 編集は記録するだけで、`src.text()` でまとめて適用する（既存の編集と同じ）。結果を再解析し、構文エラーなら `RewriteException`。
- 置き換えた（消した）ノードの内側への編集は捨てられる。外側が勝つ。既存の書き換え器の決まりと同じ。
- 同じノードに `replace` を 2 回呼んだら、後の内容になる。`replace` と `remove` の両方を呼んだら `remove` が勝つ。
- 型の解決とは `r.typeOf(node.context())` でつなぐ。

## 確かめ方

`EditTests` に追加: 種類と条件での検索、メソッドの中だけの検索、親・子・祖先、文の置き換え（1 行、複数行、タブ、CRLF）、
式の置き換え、文の削除（行ごと、行末コメントあり、行の途中）、前後への挿入（行の先頭、行の途中、複数回）、
入れ子の編集、既存の編集（呼び出しの改名、コピー）との併用、構文エラーになる書き換え。
実ファイルでは、すべての文を同じ記述で置き換えて、文字列が変わらないことを確かめる。
