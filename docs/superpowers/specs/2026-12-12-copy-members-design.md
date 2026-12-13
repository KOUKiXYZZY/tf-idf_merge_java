# メンバーのコピー 設計メモ

## 目的

古い版と新しい版の 2 つの Java ソースを読み込み、片方にあるメソッド・コンストラクタ・フィールドの定義を、
コメントや書式ごともう片方へ写す。写し先に同じものが既にあるときは写さない（スキップ）。

## やらないこと

- import 文の変更（足さない、消さない）。写したコードが必要とする import は、使う側が別に用意する。
- 写し先に既にある定義の置き換え。
- `int a, b;` から `a` だけを切り出すこと（宣言ごと写す）。
- 型の解決（シンボル表）の利用。構文だけで動かす。
- 写し元の変更。

## 作り方

検討した 3 案:

- A. 写し先のソースに渡す `newSrc.copy(member)` — 入れ先のクラスは名前で自動的に対応づける。書く量が最も少ない。**採用。**
- B. クラスを表す `ClassEdit` を新設して `cls.add(member)` — 入れ先は明示されるが、種類が増え、毎回クラスを取り出す手間がかかる。
- C. 文字列を差し込む口だけ `insertMember(className, text)` — スキップ判定やインデント直しを使う側が書くことになる。

名前の正規表現による絞り込みは、まとめて写す口を作らず、使う側が `Pattern` で書く（`copyMethods` は不採用）。

## API（パッケージ `jedit`）

```java
JavaSource oldSrc = JavaSource.parse(Path.of("old/Foo.java"));
JavaSource newSrc = JavaSource.parse(Path.of("new/Foo.java"));

for (MethodEdit m : oldSrc.methods("calc")) {
    boolean copied = newSrc.copy(m);      // 既にあれば false（スキップ）
}
newSrc.copy(oldSrc.fields("total").get(0));
Files.writeString(Path.of("new/Foo.java"), newSrc.text());
```

- `JavaSource.fields()` / `fields(String name)` — フィールド宣言。`int a, b;` は 1 つの `FieldEdit`。
- `FieldEdit` — `names()`、`text()`、`line()`、`enclosingClassName()`、`remove()`、`context()`。
- `JavaSource.copy(MethodEdit)` / `copy(FieldEdit)` — 写したら true、スキップしたら false。
- `JavaSource.copy(MethodEdit, String className)` / `copy(FieldEdit, String className)` — 入れ先のクラスを指定する版。

## 決まり

- **入れ先のクラス**: 写し元でそのメンバーを囲んでいるクラスと同じ名前のクラス。入れ子は外側からの名前の並び
  （`Outer.Inner`）で対応づける。指定する版も同じ書き方。見つからなければ `IllegalArgumentException`。
- **スキップの判定**（入れ先のクラスが直接宣言しているものと比べる）:
  - メソッド: 名前と、仮引数の型の並びが同じ。型は書かれたままの文字列から空白を除いて比べる
    （`List<String>` と `java.util.List<String>` は別物として扱う）。
  - コンストラクタ: 仮引数の型の並びが同じ。入れ先のクラス名が違う場合（クラス名を指定した場合）は、
    コンストラクタの名前を入れ先のクラス名に直して写す。
  - フィールド: 宣言している名前のどれか 1 つでも入れ先にあればスキップ。
  - 同じ実行の中で先に写したものも「既にある」と数える。
  - 写し先で `remove()` したものは「ない」、`rename()` したものは新しい名前で数える（実装時に決めた）。
- **写す範囲**: 宣言の先頭（Javadoc、直前のコメント、アノテーション、修飾子）から末尾（本体の `}` または `;`）まで。
  直前のコメントは、空行を挟まずに宣言に続いているものだけを含める。中の空白とコメントは変えない。
- **入れる位置**: フィールドは入れ先の最後のフィールド宣言の後（フィールドがなければクラスの `{` の直後）。
  メソッドとコンストラクタはクラスの最後のメンバーの後（メンバーがなければ `{` の直後）。
  メソッドの前には空行を 1 つ入れる。フィールドは直前がフィールドなら空行を入れない。
- **書式**: インデントは入れ先のクラスのメンバーの深さと字下げの単位に合わせる。改行コードは入れ先に合わせる。
- **検証**: 既存の編集と同じく、`text()` で結果を再解析し、構文エラーなら `RewriteException`。
- インターフェース・enum・record も入れ先にできる（enum は定数の並びの後の本体に入れる。
  定数だけで `;` がない enum には `;` を補う）。

## 確かめ方

`EditTests` に追加: メソッド・コンストラクタ・フィールドのコピー、スキップ（同名同引数、オーバーロードは別物）、
入れ子クラス、クラス名の指定、インデントと改行コードの変換、空のクラス、コメントと Javadoc の保持、
import が変わらないこと、同じものを 2 回写したときのスキップ、既存の編集との併用。
