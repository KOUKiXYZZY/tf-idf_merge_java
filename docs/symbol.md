# シンボル表（DB）にデータを入れる

型の解決（`resolve`、`TypeResolver`）は、クラス・メソッド・フィールドの宣言を登録した表（シンボル表）を参照して結果を出す。
この表は SQLite のファイル 1 つ（例: `symbols.db`）で、入れる方法は 2 つある。コマンドを実行する方法と、自分の Java プログラムから呼ぶ方法。

型の解決そのものの使い方は [README](../README.md) の「型の解決」の節にある。

## 1. コマンドで入れる（`./gradlew index`）

```powershell
./gradlew index --args="symbols.db --jdk --jar C:/path/to/libs --src C:/path/to/src"
```

| 引数 | 入れるもの |
|---|---|
| `symbols.db` | 表のファイル。なければ作り、あれば追加・更新する |
| `--jdk` | 動かしている JDK のクラス（`String`、`List` など） |
| `--jar <jar かフォルダー>` | ライブラリの jar。フォルダーなら中の jar すべて。何回でも書ける |
| `--src <フォルダー>` | 自分のソース。フォルダーの下の `.java` を全部。何回でも書ける |

別々に実行してもよい。同じファイルに追加されていく。

```powershell
./gradlew index --args="symbols.db --jdk"
```

```powershell
./gradlew index --args="symbols.db --src C:/path/to/src"
```

- パスは `/` で書く（`--args` の引用符の中では、`\` がエスケープとして扱われることがある）。
- 相対パスは、プロジェクトのルートのフォルダーから見たものになる。

## 2. 自分の Java プログラムから入れる

```java
try (SymbolDb db = SymbolDb.open(Paths.get("symbols.db"))) {
    db.indexJdk();
    db.indexJars(Arrays.asList(Paths.get("libs/foo.jar"), Paths.get("libs/bar.jar")));
    db.indexSources(Arrays.asList(Paths.get("src/main/java")));
}
```

`indexJars` と `indexSources` には、それぞれまとめて 1 回で渡す（jar どうしが互いのクラスを参照していることがあるため）。

## 入ったかどうかを確かめる

```powershell
./gradlew index --args="symbols.db --show java.util.List#get"
```

クラスだけなら `--show com.example.Foo`。実行すると、入っている件数（型、継承関係、メソッド、フィールド）も表示される。

プログラムからは `db.type(fqn)`、`db.methods(fqn, name)`、`db.field(fqn, name)`、`db.relations(fqn)`、`db.stats()` で検索できる。

## 知っておくこと

- **入れる順番は JDK → jar → ソース。** ソースに書かれた型の名前を、先に入っている JDK と jar のクラスと照合して解決するため。
  1 回のコマンドでまとめて渡せば、この順で処理される。
- **2 回目以降は速い。** JDK は同じ版なら何もしない。jar も変わっていなければ読み直さない。
- **ソースは 1 つでも変わると、渡したもの全部を読み直す。**
- **jar を入れ替えたら、表を作り直す。** `symbols.db` を消してから実行し直すのが確実
  （ソース側の型の名前が、古い jar をもとに解決されたまま残るため）。
- **JRE ではなく JDK で動かす。** JDK と jar のクラスを読むのに javac を使う。
- **ソースが使っている jar は全部渡す。** 渡していないライブラリの型は「不明」になる。
  `./gradlew resolve --args="symbols.db C:/path/to/src"` の理由の内訳に
  「型がシンボル表にない」「親の型がシンボル表にない」が多ければ、jar の渡し忘れ。

## フォルダーの構成と package

クラスがどのパッケージに属するかは、ファイルの先頭の `package` 文から読む。フォルダーの場所とファイル名は見ない。
そのため、ソースの置き場所が `package` の構成と合っていなくても、正しく入る。

- `package` 文が実際と違っていると、書かれている内容のとおりに扱う（書かれていなければパッケージなし）。
- 同じパッケージ・同じ名前のクラスが 2 つあると、区別できない。古い版と新しい版のソースを 1 つの表に入れる場合などは、
  版ごとに表のファイルを分ける。

## 表の中身

SQLite のファイルなので、SQLite を開けるソフトでも中身を見られる。

| テーブル | 内容 |
|---|---|
| `types` | クラス、インターフェース、enum など。完全な名前（`fqn`）、パッケージ、種類、型引数、取得元（JDK / JAR / SOURCE） |
| `type_relations` | 継承と実装の関係（どの型が、どの型を親に持つか） |
| `methods` | メソッドとコンストラクタ。名前、仮引数の型、戻り値の型、可変長引数かどうか |
| `fields` | フィールド。名前、型、ソースでの行 |
| `sources` | 読み込んだもの（JDK、jar、ソース）の記録。変わっていないものを読み直さないために使う |
