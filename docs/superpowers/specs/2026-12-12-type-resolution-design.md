# 型の解決（シンボル表＋式の型）設計

日付: 2026-12-12

## 目的と理由

`jedit` の書き換えは、今は名前と引数の個数でしか対象を絞れない。同名メソッドや別クラスの同名呼び出しを区別し、戻り値の型などを見て書き換えを決められるよう、型を解決する。

利用者の方針:

- JDK、ライブラリ（jar）、プロジェクト内の複数ファイルの宣言を、最初にシンボル表として SQLite に入れておく。
- 既存の `Desktop\ANTLR\app`（`symbols` / `type_relations` を SQLite に保存し、import から型名を推測する実装）の考え方を土台にする。そこで未対応だった「JDK や jar の中身」と「連鎖する式の型」を埋める。
- パッケージは編集 API と分ける。
- JDK とライブラリの宣言は、javac の宣言読み取り API で読む（利用者が選択）。

## ゴール

1. JDK・jar・プロジェクトのソースから、クラス・メソッド・フィールド・継承関係を SQLite に保存する。2 回目以降は作り直さずに使える。
2. Java ソース 1 ファイルの中の式について、型を求める。
3. メソッド呼び出しと `new` について、解決先（宣言しているクラス、引数の型、戻り値の型）を求める。オーバーロードは引数の型で選ぶ。
4. 解決結果を `jedit` の `CallEdit` / `MethodEdit` と対応づけ、書き換えの絞り込みに使える。
5. 解けなかった式は「不明」と明示して返し、理由つきで一覧にできる。

## ゴールにしないもの（第 1 段階）

- ラムダとメソッド参照の型。ラムダの仮引数は型が明示されていなければ不明とし、その仮引数を使う式も不明になる。
- 総称メソッドの完全な型推論。実引数の型からの単純な当てはめだけを行い、代入先の型からの推論、ダイヤモンド（`new ArrayList<>()`）の型引数の推論はしない。
- 交差型、ワイルドカードのキャプチャ変換、アクセス可否の検査。
- アノテーション処理で生成されるメンバー（Lombok の getter など）。ソースにもクラスファイルにもないので、不明になる。
- コンパイルエラーの検出。入力は正しくコンパイルできるソースだと仮定する。
- 既存の `Desktop\ANTLR\app` の変更、およびその `symbols.db` との互換。

## 失敗とみなすもの

- 間違った型や間違った解決先を、確かなものとして返す。迷ったら不明にする。
- `jedit` 本体（編集 API）が、型解決や SQLite に依存するようになる。

## 制約

- Windows、JDK 21。ビルドは既存の `build.ps1`。
- 追加でダウンロードするもの（Maven Central から、利用者の許可が必要）:
  - `sqlite-jdbc-3.46.1.3.jar`（既存プロジェクトと同じ版）
  - `slf4j-api-1.7.36.jar`、`slf4j-nop-1.7.36.jar`（`sqlite-jdbc` が要求するログ部品と、その警告を止める空の実装）
- javac の API は、JDK 付属のモジュール `jdk.compiler` のものを使う。宣言の読み取りだけに使い、式の型を解く処理には使わない。

## 検討した作り方

JDK とライブラリの宣言の読み方:

1. **javac の宣言読み取り API**: クラスファイルから宣言だけを読む。総称型が取れ、依存 jar が欠けていても読め、対象の JDK を切り替えられる。
2. **リフレクション**: 短く書けるが、依存 jar が欠けるとクラスごと読めず、動かしている JDK に固定される。
3. **ソースを ANTLR で解析**: ライブラリはソースがないことが多く、JDK 全体では数分かかる。

利用者は **1** を選んだ。プロジェクト内のソースは ANTLR の木から読む。

式の型の求め方は、自前で作る（利用者の方針）。javac に式の型まで聞く近道は使わない。

## 設計

### パッケージ

| パッケージ | 役割 | 依存 |
|---|---|---|
| `jedit`（既存） | 編集 API | ANTLR のみ |
| `jedit.symbols` | シンボル表の作成・保存・検索 | SQLite、javac API、`jedit.parser` |
| `jedit.resolve` | 式の型と呼び出し先の解決 | `jedit`、`jedit.symbols` |

`jedit` 側の変更は、解決器がパース木に届くための公開の取り出し口（`JavaSource.tree()`、`CallEdit.context()`、`MethodEdit.context()`）を足すだけにする。

### シンボル表（SQLite）

種別や関係の名前は既存の実装に合わせる（`CLASS`、`INTERFACE`、`ENUM`、`METHOD`、`CONSTRUCTOR`、`FIELD`、`ENUM_CONSTANT`、`EXTENDS`、`IMPLEMENTS`、`access_modifier`、`is_static`、`is_final`）。

| 表 | 列 |
|---|---|
| `types` | `id`、`fqn`（一意。入れ子は `java.util.Map.Entry`）、`package`、`simple_name`、`outer_fqn`、`kind`（上記に `RECORD`、`ANNOTATION` を追加）、`type_params`、`access_modifier`、`is_static`、`is_final`、`is_abstract`、`origin`（`JDK` / `JAR` / `SOURCE`）、`origin_path`（モジュール名 / jar のパス / ソースファイル）、`line` |
| `type_relations` | `type_id`、`relation`、`parent_type`（型引数つきの完全修飾名。例 `java.util.AbstractList<E>`） |
| `methods` | `id`、`type_id`、`kind`、`name`、`param_count`、`param_types`、`return_type`、`type_params`、`access_modifier`、`is_static`、`is_abstract`、`is_varargs`、`line` |
| `fields` | `id`、`type_id`、`kind`、`name`、`type`、`access_modifier`、`is_static`、`is_final`、`line` |
| `sources` | `origin_path`、`origin`、`fingerprint`（大きさと更新時刻）、`indexed_at` |

- 型は、完全修飾名に直した文字列で持つ（`java.util.List<java.lang.String>`、`int[]`、型変数 `E`、`? extends java.lang.Number`）。
- JDK と jar からは private でないメンバーだけを入れる。ソースからは全メンバーを入れる。
- ローカル変数と仮引数は入れない（ブロックごとの有効範囲が要るので、解決時にその場で扱う）。
- `sources` を見て、変わっていない JDK・jar・ソースファイルは読み直さない。変わったソースファイルは、そのファイルの行を消して入れ直す。
- 索引: `types(simple_name)`、`types(package)`、`methods(type_id, name)`、`fields(type_id, name)`。

### シンボル表の作成

- **JDK**: 動かしている JDK の全モジュールの型を読む。
- **jar**: 指定された jar の中のクラス名を列挙し、javac の API で各クラスの宣言を読む。指定した jar 全体をクラスパスとして渡す。
- **ソース**: 2 回に分けて読む。1 回目で全ファイルの型名を登録し、2 回目でメンバーを登録する（シグネチャ中の型名を完全修飾名に直すため）。JDK と jar を先に入れておく必要がある。
- 型名を完全修飾名に直す順序: 型変数 → 囲んでいるクラスとその親の入れ子型 → 単一 import → 同じパッケージ → ワイルドカード import → `java.lang`。直せなかった名前はそのまま残し、解決時に不明として扱う。

### 式の型の解決

1 ファイルのパース木をたどり、各式の型を求めて覚えておく。

- **有効範囲**: ブロック、メソッドの仮引数、`for`、拡張 `for`、`try` の資源、`catch`、`instanceof` のパターン変数、ラムダの仮引数（型が明示されたものだけ）。
- **名前**: ローカル変数 → 囲んでいるクラスのフィールド（親クラスのものを含む）→ static import → 型名（static メンバーへのアクセス用）。
- **式**: リテラル、`this` / `super`、フィールドアクセス、配列アクセス、メソッド呼び出し、`new`、キャスト、演算子、三項演算子、代入、`var`（初期化式の型）、拡張 `for` の変数（`Iterable<T>` の `T`、配列の要素型）。
- **メンバーの検索**: レシーバの型とその親をさかのぼって探す。`List<String>` のように型引数があれば、メンバーの型の中の型変数を置き換える。
- **オーバーロードの選択**: 名前と引数の個数（可変長引数を含む）で候補を絞り、「そのまま渡せる → ボクシングすれば渡せる → 可変長引数として渡せる」の順に当てはめ、残った中で最も限定的なものを選ぶ。型が不明な実引数は、何にでも渡せるものとして扱う。
- **1 つに決まらないとき**: 解決先は不明とする。ただし残った候補の戻り値の型がすべて同じなら、式の型はその型とする。
- **総称メソッド**: 実引数の型から型変数を当てはめる。決まらない型変数は不明とする。

### 使い方

```java
SymbolDb db = SymbolDb.open(Path.of("symbols.db"));
db.indexJdk();
db.indexJars(List.of(Path.of("libs/foo.jar")));
db.indexSources(Path.of("src/main/java"));

JavaSource src = JavaSource.parse(Path.of("src/main/java/com/example/App.java"));
Resolution r = new TypeResolver(db).resolve(src);

for (CallEdit c : src.calls("calc")) {
    ResolvedMethod m = r.target(c);          // 解けなければ null
    if (m != null && m.owner().equals("com.example.Foo") && m.returnType().equals("int")) {
        c.rename("compute");
    }
}
```

- `Resolution.target(CallEdit)`: 解決先。`owner()`（宣言しているクラス）、`name()`、`parameterTypes()`、`returnType()`（宣言どおりの型）、`origin()`。
- `Resolution.typeOf(CallEdit)`: その呼び出し式の型（型引数を置き換えたあと）。不明なら `null`。
- `Resolution.receiverType(CallEdit)`: レシーバの型。
- `Resolution.signature(MethodEdit)`: 宣言の仮引数と戻り値の型を完全修飾名に直したもの。
- `Resolution.typeOf(ParserRuleContext)`: 任意の式の型。
- `Resolution.unresolved()`: 解けなかった式の一覧（行、記述、理由）。

### 確認方法

- **単体テスト**: 小さなソースで、式ごとに期待する型と解決先を照合する。JDK のシンボル表はテスト用に 1 回作って使い回す。
- **実ファイルでの計測**: 手元のプロジェクトで、呼び出しのうち解決できた割合と、不明の理由の内訳を出す。
- **javac との突き合わせ**: JDK だけに依存するソース（JDK 付属ソースの一部と手元のサンプル）を javac にも型検査させ、呼び出しの解決先と戻り値の型が一致するかを数える。解決器が「分かった」と答えたのに javac と違う件数を 0 にすることを目標にする。これはテスト用の道具で、ライブラリ本体は javac に式の型を聞かない。

## 進め方

独立して動かして確かめられる順に作る。

1. シンボル表の入れ物と、JDK・jar の読み取り。
2. ソースの読み取り（型名を完全修飾名に直す処理を含む）。
3. 式の型の解決（総称型なし）とオーバーロードの選択。
4. 型引数の置き換えと、総称メソッドの単純な当てはめ。
5. `jedit` との対応づけ、実ファイルでの計測、javac との突き合わせ。

## 実装者に任せること

- javac の API の具体的な呼び出し方と、JDK の全モジュールの型を列挙する方法。
- 型を表す内部のクラスの形と、型の文字列との相互変換。
- クラス分割、内部の名前、表の細かい列の型。
- 「最も限定的なもの」の判定の細部（Java 言語仕様に沿う範囲で）。
- JDK のシンボル表を作る時間が長い場合の、テストでの使い回し方。
