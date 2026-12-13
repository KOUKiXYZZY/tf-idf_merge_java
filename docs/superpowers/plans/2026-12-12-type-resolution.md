# 型の解決 実装計画

**Goal:** JDK・jar・ソースの宣言を SQLite のシンボル表に入れ、式の型と呼び出し先を解決して `jedit` の編集対象と対応づける。

**Architecture:** `jedit.symbols` が表の作成と検索、`jedit.resolve` が 1 ファイルの式の型付けを受け持つ。型は完全修飾名に直した文字列で表に入れ、解決器がそれを型の木に読み直して使う。`jedit` 本体は両者に依存しない。

**Tech Stack:** Java 21、ANTLR 4.13.2、sqlite-jdbc 3.46.1.3、JDK 付属の javac API（`javax.lang.model`、宣言の読み取りのみ）。

**Spec:** `docs/superpowers/specs/2026-12-12-type-resolution-design.md`

## Global Constraints

- 迷ったら不明にする。間違った型や解決先を確かなものとして返さない。
- `jedit` に足すのは `JavaSource.tree()`、`CallEdit.context()`、`MethodEdit.context()` だけ。
- 型の文字列の書式: `java.util.Map<K, V>`、`int[]`、`? extends java.lang.Number`、入れ子は `java.util.Map.Entry`。javac 由来とソース由来で同じ書式にする。
- 事前の試行で確認済み: javac の API で JDK 21 の 71 モジュール・最上位の型 15,290 個を約 2.4 秒で列挙できる。型の列挙は jrt ファイルシステムと jar の項目名から行い、`Elements.getTypeElement` で宣言を読む。

## Review Focus

1. 型引数が不明な型（`new ArrayList<>()`、束縛できない総称メソッド）から先を、推測で埋めない。
2. 親の型が表にない（jar を渡していない）クラスで、継承したかもしれないメンバーを別のものに解決しない。
3. 実引数の型が不明（ラムダなど）で候補が複数残るとき、「最も限定的」を選ばない。
4. メソッドの型変数とクラスの型変数が同名のとき、置き換えを取り違えない。
5. ローカル変数がフィールドを隠す場合、外側のクラスのメンバーを内側から呼ぶ場合。

## Tasks

1. **シンボル表と JDK・jar**: `SymbolDb`（open、検索、書き込み）、`TypeInfo` / `MethodInfo` / `FieldInfo` / `TypeRelation`、`TypePrinter`、`ElementsIndexer`。確認: `java.util.List` の `get` が `E`、`java.util.Map.Entry` が引ける、jar（ANTLR）の型が引ける。
2. **ソース**: `RawType`、`FileContext`、`TypeNames`、`SourceIndexer`。確認: サンプルのフィールド・メソッド・継承が完全修飾名で入る、enum と record の暗黙のメンバーが入る、変わらないファイルは読み直さない。
3. **式の型（総称型なし）**: `JavaType`、`Members`（メンバー検索、部分型、オーバーロード）、`TypeResolver`、`Resolution`、`ResolvedMethod`。確認: 変数・フィールド・連鎖・`new`・演算子・オーバーロード。
4. **総称型**: 型引数の置き換え、`asSuper`、総称メソッドの当てはめ、`var`、拡張 for。確認: `List<String>.get(0)` が `String`、`map.entrySet()` の連鎖、`List.of("a")`。
5. **対応づけと計測**: `Resolution.target(CallEdit)` ほか、実ファイルで解決率と不明の内訳を出す道具。
6. **javac との突き合わせ**: テスト用の道具で、解決器が答えた呼び出しについて解決先と宣言の戻り値型を javac と比べる。不一致 0 を目標にする。
