# jmerge — メソッド単位の比較とマージ

2 つの Java ソース（left / right）を、メソッド・コンストラクタ・フィールドの単位に分けてペアにし、
ペアごとの差分を出し、**自分で書いた規則**で「left を採用する／right のまま／削除する」を決めて、結果を作る。
解析と書き換えは `jedit`、行の差分は java-diff-utils 4.18 を使う。

## 使い方

クラスは種類ごとのパッケージに分かれている。

| パッケージ | 中身 |
|---|---|
| `jmerge` | `Options`（設定） |
| `jmerge.diff` | 比較とマージ: `MemberDiff`、`MemberPair`、`Kind`、`Status` |
| `jmerge.region` | マージの禁止領域: `Region`、`RegionKind`、`Marker` |
| `jmerge.review` | 手動マージの調査: `MergeReview`、`FolderReview`、`MemberReview`、`HunkChoice`、`Choice`、`Similarity` |

```java
import jedit.JavaSource;
import jmerge.Options;
import jmerge.diff.MemberDiff;
import jmerge.diff.MemberPair;
```

以前はすべてパッケージ `jmerge` にあった。前の版から移るときは、`Options` 以外の import を上の表のとおりに直す。
直接起動するクラスの名前も、`jmerge.FolderReview` から `jmerge.review.FolderReview` に変わった（`./gradlew review` はそのまま使える）。

補完には、説明が「内部用。」で始まるクラスやメンバーも出てくる（`Member`、`Lines`、`Regions`、`Options.context` など）。
パッケージをまたいでライブラリの中で使うために公開しているもので、利用者が呼ぶものではない。

```java
JavaSource left = JavaSource.parse(Paths.get("old/Foo.java"));
JavaSource right = JavaSource.parse(Paths.get("new/Foo.java"));

MemberDiff diff = MemberDiff.of(left, right, Options.defaults().names("old/Foo.java", "new/Foo.java"));

// 1. 差分を確認する
for (MemberPair p : diff.pairs()) {
    System.out.println(p.key() + "  " + p.status());   // Foo#calc(int)  CHANGED
    System.out.print(p.unifiedDiff());                 // --- old/Foo.java:2 / +++ new/Foo.java:2 / @@ ...
}

// 2. 規則を書く（ここが自分のプログラム）
for (MemberPair p : diff.pairs()) {
    switch (p.status()) {
        case CHANGED:
        case LEFT_ONLY:
            p.takeLeft();
            break;
        case RIGHT_ONLY:
            if (p.name().startsWith("old")) {
                p.drop();
            }
            break;
        default:
            break;
    }
}

// 3. 結果（right をベースにした全文）と、何をしたかの一覧
Files.write(Paths.get("out/Foo.java"), diff.result().getBytes(StandardCharsets.UTF_8));
System.out.print(diff.report());
```

渡した `left` / `right` は変更しない。操作を 1 つも呼ばなければ `result()` は right と同じ文字列。

## ペア（`MemberPair`）

| メソッド | 内容 |
|---|---|
| `status()` | `SAME` / `CHANGED` / `LEFT_ONLY` / `RIGHT_ONLY` |
| `kind()` | `METHOD` / `CONSTRUCTOR` / `FIELD` |
| `key()` | `Foo#calc(int,String)`、`Foo#<init>(int)`、`Outer.Inner#total` |
| `className()` / `name()` | 囲んでいるクラス（入れ子は `Outer.Inner`）／名前 |
| `leftText()` / `rightText()` | 記述（直前に続くコメントから末尾まで。インデントは取り除いてある） |
| `leftLine()` / `rightLine()` | ファイルでの開始行 |
| `sameText()` | コメントや空白まで同じか |
| `unifiedDiff()` / `deltas()` | unified diff の文字列／java-diff-utils の `AbstractDelta` の一覧 |
| `regions()` / `leftRegions()` | このメンバーの right 側／left 側にある禁止領域 |
| `takeLeft()` | left の定義を採用する。right のメンバーをまるごと置き換える（LEFT_ONLY なら right へ追加する） |
| `takeLeftBeforeComment(text)` | left の定義を採用し、そのメンバーの前（上の行）にコメントを書く |
| `takeRightBeforeComment(text)` | right の定義をそのまま残し、そのメンバーの前（上の行）にコメントを書く |
| `comment(text)` / `comment()` | left を採用したときに書くコメントを設定する／取得する |
| `drop()` | right から削除する |
| `keepRight()` | 呼んだ操作を取り消す |
| `preview()` | `takeLeft()` したらどうなるか（実行せずに確認する）。left の記述を right のインデントに合わせたもの |
| `notes()` | 最後の操作の説明（結果に入らなかった right の禁止領域など） |

ペアにする基準:

- 対象は名前のあるクラス（インターフェース、enum、record、入れ子を含む）のメソッド・コンストラクタ・フィールド。
  無名クラスやメソッドの中のクラスのメンバーは、それを含む外側のメンバーの一部として扱う。
- メソッドは「クラス + 名前 + 仮引数の型の並び」でペアにする（オーバーロードは別のペア）。仮引数の名前は比較しない。
- フィールドは「クラス + 名前」。`int a, b;` は 1 つの宣言として扱い、名前のどれかが一致すればペアにする。
- 並びは right に出てくる順。left にしかないものは、left で直前にあるメンバーのペアの後ろ。
- `SAME` は、空白・改行・コメント以外の字句が同じ、という意味（コメントだけ違うものは `SAME` で `sameText()` が false）。
  テキストブロック（`"""`）は、内容の外側のインデントを除いて比べる。
- 差分は、left のインデントの単位（タブ／空白）を right に合わせてから取る。

## left を採用したメンバーにコメントを残す

```java
p.takeLeftBeforeComment("old から採用 2026-12-15");
```

結果では、採用したメンバーの上（そのメンバーに付いている Javadoc などよりも上）に、right のインデントと改行に合わせて書かれる。

```java
    // old から採用 2026-12-15
    /** 合計を返す。 */
    int total() {
```

- 行ごとに、`//` で始まっていなければ頭に `// ` を付ける。複数行（`\n` 区切り）も渡せる。
- 全体が `/* ... */` の形なら、そのまま使う。
- left にしかないメンバーを追加するときも、追加したメンバーの上に書かれる。
- コメントとして読めない文字列（コードが混ざっている、`/*` が閉じていない）は `IllegalArgumentException`。このとき left も採用しない。
- `takeLeft()` と `comment(text)` を別々に呼んでも同じ（順番はどちらでもよい）。`comment(null)` で取り消す。
- `report()` には `コメント: // ...` として出る。

## right を残したメンバーにコメントを残す

```java
p.takeRightBeforeComment("new のまま（old の変更は不要）");
```

right のメンバーの記述は変えず、その上にコメントだけを書く。書き方のルール（`//` の付け方、ブロックコメント、インデント、
読めない文字列のエラー）は `takeLeftBeforeComment` と同じ。

- right にないメンバー（`LEFT_ONLY`）に呼ぶと `IllegalStateException`。
- メンバーの中の禁止領域は、right の記述の一部としてそのまま残る。
- `SAME`（両方で同じ）や `RIGHT_ONLY` のメンバーにも使える。
- あとから `takeLeftBeforeComment` を呼べば left を採用する側に変わる（最後に呼んだものが有効）。`keepRight()` で取り消す。
- `report()` には `takeRight  コメント: // ...` として出る。

## マージの禁止領域

次の行コメントの対で囲んだ範囲（マーカーの行を含む）を、禁止領域と呼ぶ。

```java
// ADD開始 <K-12>
audit(a);
// ADD終了 <K-12>
```

- 種類は `ADD` / `MOD` / `DEL`。番号は `<` と `>` の間の任意の文字（英字・ハイフンなども可）。空白の入れ方は自由。
- 同じ種類・同じ番号の「開始」と「終了」を対にする。入れ子にできる。
  対にならないマーカーは領域にせず、`unmatchedMarkers()` と `report()` に出す。
- マーカーになるのは行コメントだけ。文字列やブロックコメントの中に書かれたものはマーカーにしない。

扱いは次の 2 つだけ。

- **left の禁止領域は必ず残す。** left を採用すると、left のメンバーの記述がそのまま結果に入るので、その中の領域も一緒に入る。
  left のメンバーを外から囲んでいる領域は、そのマーカーをメンバーの前後に書く（下の「メンバーを外から囲む left の領域」）。
- **right の禁止領域はマージしない。** left を採用したメンバーは left の記述でまるごと置き換わり、right のメンバーの中にあった領域は結果に入らない。
  left の記述の中に right の領域を混ぜることはしない。

```java
// left                    // right                   // takeLeft() の結果
int f() {                  int f() {                  int f() {
    a();                       a();                       a();
    // MOD開始 <L>             // ADD開始 <X>             // MOD開始 <L>
    return 1;                  log();                     return 1;
    // MOD終了 <L>             // ADD終了 <X>             // MOD終了 <L>
}                              return 2;              }
                           }
```

結果に入らなかった right の領域は、中身ごと `notes()` と `report()` に出る（例: `right の ADD <X> は採用しなかった: log();`）。
right の領域を残したいメンバーは、`takeLeft()` を呼ばなければよい（right のまま残り、中の領域もそのまま残る）。
規則の中で `p.regions().isEmpty()` を見て決められる。

細かい動き:

| 状況 | 動き |
|---|---|
| right の領域がメンバーをまるごと含む | メンバーだけを置き換える。マーカーはメンバーの外にあるので、そのまま残る |
| right の領域がメンバーの途中から外まで続いている | メンバーを置き換える。メンバーの中にあった側のマーカーがなくなるので、`notes()` に出す |
| left の領域がメンバーの途中から外まで続いている | メンバーの中にある側のマーカーだけが結果に入る。`notes()` に出す |
| LEFT_ONLY を追加する位置が right の領域の中 | 領域の終わりの後ろに追加する（right の領域の中には入れない） |
| `drop()` するメンバーの中に right の領域がある | 領域ごと削除する。`notes()` に出す |

### メンバーを外から囲む left の領域

left のメンバーを外から囲んでいる領域は、マーカーの行がメンバーの記述の外にある。
`takeLeft()` は、このマーカーをメンバーの前後に書いて、結果に入れる。

```java
// left                    // right                   // takeLeft() の結果
// ADD開始 <L>             void f() {                 // ADD開始 <L>
void f() {                     right();               void f() {
    left();                }                              left();
}                                                     }
// ADD終了 <L>                                        // ADD終了 <L>
```

- 開始マーカーは、メンバーに付いている Javadoc などや、`takeLeftBeforeComment` のコメントよりも上に書く。
- 入れ子の領域は、外側から順に書く。left にしかないメンバーを追加するときも、同じように書く。
- マーカーは `// ADD開始 <L>` の形にそろえて書く（left での空白の入れ方は引き継がない）。
- right で、同じ種類・番号の領域が既にそのメンバーを囲んでいるときは、書かない（二重にしない）。
- 1 つの領域が複数のメンバーを囲んでいるときは、採用したメンバーごとに、そのメンバーだけを囲むマーカーを書く。
  2 つとも採用すると、同じ番号の領域が 2 つ並ぶ。
- 入れたマーカーは `notes()` と `report()` に出る（例: `left の ADD <L> のマーカーも結果に入れた`）。

## コメントの扱い

- メンバーの直前に続くコメント（Javadoc など）と、メンバーの中のコメントは、メンバーと一緒に扱う（採用・削除のときに一緒に移動する）。
- メンバーの外のコメント（空行で離れたコメント、行末コメント、クラスの先頭のコメントなど）は、常に right のまま。
- 禁止領域のマーカーの行は、メンバーの直前に続くコメントには含めない。
- `drop()` は、メンバーの範囲（直前に続くコメントから末尾まで）だけを削除する。
- import、package、クラスの宣言そのもの、enum の定数は変更しない（常に right のまま）。

## 手動マージの調査（`MergeReview`）

メンバーを手動でマージしたあと、その結果が差分ブロック（left と right で違っている連続した行）ごとに left と right のどちらを選んだかを調べる。

```java
MergeReview review = MergeReview.of(left, right, JavaSource.parse(Paths.get("merged/Foo.java")));
for (MemberReview m : review.members()) {
    for (HunkChoice h : m.hunks()) {
        System.out.println(m.key() + " left:" + h.leftLine() + " " + h.choice()
                + " " + h.leftScore() + " " + h.rightScore());
    }
}
System.out.print(review.report());
// Foo#calc(int)
//   left:3 right:3 merged:3  LEFT     left=0.68 right=0.31
```

- 対象は、left と right で違いがあり（`CHANGED`）、マージした結果にもあるメンバー。ないものは `missingInMerged()`。
- 差分ブロックは left と right の行の差分 1 つ。前後の同じ行をマージした結果の中で探し、その間をその差分ブロックに対応する行とする。
  隣の行がマージした結果にないときは、範囲を外側へ広げて比べる（`widened()` が true）。
- 判定（`choice()`）:

| 値 | 意味 |
|---|---|
| `LEFT` / `RIGHT` | その側と行がそのまま一致（`exact()` もその値）、または類似度がその側のほうがはっきり高い |
| `BOTH` | left の行と right の行が、両方そのまま入っている |
| `NEITHER` | どちらとの類似度も低い（既定 0.2 未満） |
| `UNCLEAR` | 類似度の差が小さい（既定 0.1 未満）。人の確認が必要な差分ブロック |

- しきい値は `Options.defaults().thresholds(0.2, 0.1)` で変える。
- 差分ブロックの外（left と right で同じ行）を手動で書き換えた場合は、調査の対象にならない。

### フォルダーをまとめて調べる（`FolderReview`）

手動でマージしたファイルを 1 つのフォルダーに置いておき、まとめて調べる。どのファイルも変更しない。

```powershell
./gradlew review --args="C:/work/old C:/work/new C:/work/merged --csv=C:/work/review.csv"
```

引数は順に、left のフォルダー、right のフォルダー、手動マージのフォルダー。

```
== C:\work\merged\Foo.java
   left:  C:\work\old\src\a\Foo.java
   right: C:\work\new\src\a\Foo.java
Foo#calc(int)
  left:4 right:4 merged:4  LEFT     行が一致
  left:6 right:6 merged:6  NEITHER  left=0.00 right=0.00
== 集計
ファイル 1（調査できない 0）、メンバー 1、差分ブロック 2
LEFT 1 / RIGHT 0 / BOTH 0 / NEITHER 1 / UNCLEAR 0、範囲を広げて比較 0
人の確認が必要な箇所（NEITHER、UNCLEAR、範囲を広げて比較）:
  Foo.java:6  Foo#calc(int)  NEITHER  left=0.00 right=0.00
```

- 手動マージのフォルダーの中の `.java` を全部調べる（サブフォルダーも含む）。
- 対応する left / right のファイルは、それぞれのフォルダーの下から**同じファイル名**で探す。
  同じ名前が複数あるときは、`package` が同じものを選ぶ。それでも 1 つに決まらなければ、そのファイルは「調査できない」として理由を出す。
- 手動マージのフォルダーが left や right のフォルダーの中にあっても、その中は探す対象にしない。
- 類似度の計算に使う単語の重み（idf）は、見つかった left と right のファイル全部のメンバーから計算する
  （1 ファイルずつ調べるより、珍しい単語とありふれた単語の差がはっきり出る）。

| 指定 | 内容 |
|---|---|
| `--encoding=MS932` | ファイルの文字コード（既定は UTF-8） |
| `--csv=出力先.csv` | 差分ブロック 1 つを 1 行にした CSV を書き出す（Excel で開けるよう BOM つき UTF-8） |
| `--low=0.2` / `--margin=0.1` | `NEITHER` / `UNCLEAR` のしきい値 |
| `--comments` | コメントの中の単語も類似度の計算に含める |

CSV の列: `file, member, leftLine, rightLine, mergedLine, choice, exact, leftScore, rightScore, widened, problem`

プログラムからも使える。

```java
FolderReview review = FolderReview.of(Paths.get("old"), Paths.get("new"), Paths.get("merged"));
for (FolderReview.FileReview f : review.files()) {
    if (f.review() == null) {
        System.out.println(f.merged() + ": " + f.problem());
    }
}
review.counts();   // 判定ごとの差分ブロックの数
review.report();
review.csv();
```

### 類似度（`Similarity`）

TF-IDF とコサイン類似度を、ライブラリを使わずに計算している。

- 単語として数えるのは Java の字句（識別子、予約語、リテラル、演算子）。かっこ・セミコロン・カンマ・ピリオドは数えない。
  コメントは既定で数えない（`Options.commentsAsTerms(true)` で、コメントの中の単語も数える）。
- 文書は left と right のメンバー 1 つずつ。`idf = ln((1 + 文書数) / (1 + その単語を含む文書数)) + 1`。
- 単独でも使える: `Similarity.tfidf(left, right).score("a(x);", "a(y);")`、`idf("x")`。

## 設定（`Options`）

| メソッド | 既定 | 内容 |
|---|---|---|
| `names(left, right)` | `left` / `right` | unified diff とレポートに出す名前 |
| `context(n)` | 3 | unified diff で、違いの前後に出す行数 |
| `algorithm(a)` | `MYERS` | 行の差分の方式。`MYERS_LINEAR_SPACE` はメモリを抑えた版 |
| `thresholds(low, margin)` | 0.2 / 0.1 | `NEITHER` と `UNCLEAR` のしきい値 |
| `commentsAsTerms(b)` | false | 類似度の計算にコメントの単語を含める |

java-diff-utils の本体 jar に入っている差分の方式は Myers 法の 2 種類だけ（histogram 法は別モジュールで、JGit が要る）。

## 対象外

- 同じ行に複数のメンバーが書かれているソース。
- 引数の型の書き方が違うだけのメソッド（`List<String>` と `java.util.List<String>` など）は別のメソッドとして扱う。
- 名前を変えたメンバーの追跡（片方にしかないもの 2 つとして出る）。
- テキストブロックを含むメンバーを採用するとき、インデントは行ごとに right に合わせて付け直す（値は変わらない）。

## ビルドとテスト

ソースは `jedit` と同じプロジェクトにある（`src/main/java/jmerge` と、その下の `diff`、`region`、`review`。テストは `src/test/java/jmerge`）。JDK 8 以上でビルドできる。

```powershell
./gradlew build
```

コンパイルして、テスト（`mergeTests` を含む）を実行し、`build/libs/jedit-1.0.jar` を作る。`jmerge` のクラスもこの jar に入る。
`jmerge` のテストだけなら `./gradlew mergeTests`。

直接起動するときのクラスパスは `build/libs/jedit-1.0.jar;lib/*`。

```powershell
java -cp "build/libs/jedit-1.0.jar;lib/*" jmerge.review.FolderReview C:\work\old C:\work\new C:\work\merged
```

## 構成

| パッケージ | ファイル | 役割 |
|---|---|---|
| `jmerge` | `Options` | 設定 |
| `jmerge.diff` | `MemberDiff` | ペアの作成、`result()`、`report()` |
| | `MemberPair` | ペア 1 つ。差分、`takeLeft` / `drop`、コメント |
| | `Status` / `Kind` | ペアの状態とメンバーの種類（列挙） |
| | `Member` / `Lines` | メンバーの切り出し、行の差分（内部用） |
| `jmerge.region` | `Region` / `Marker` / `RegionKind` | 禁止領域とマーカー |
| | `Regions` | マーカーの読み取り（内部用） |
| `jmerge.review` | `MergeReview` / `MemberReview` / `HunkChoice` / `Choice` | 手動マージの調査 |
| | `FolderReview` | フォルダーをまとめて調べる（`review` の本体） |
| | `Similarity` | TF-IDF |
