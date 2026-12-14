# jmerge — メソッド単位の比較とマージ

2 つの Java ソース（left / right）を、メソッド・コンストラクタ・フィールドの単位にばらして組にし、
組ごとの差分を出し、**自分で書いた規則**で「left を採る／right のまま／消す」を決めて、結果を作る。
解析と書き換えは `jedit`、行の差分は java-diff-utils 4.18 を使う。

## 使い方

```java
JavaSource left = JavaSource.parse(Path.of("old/Foo.java"));
JavaSource right = JavaSource.parse(Path.of("new/Foo.java"));

MemberDiff diff = MemberDiff.of(left, right, Options.defaults().names("old/Foo.java", "new/Foo.java"));

// 1. 見る
for (MemberPair p : diff.pairs()) {
    System.out.println(p.key() + "  " + p.status());   // Foo#calc(int)  CHANGED
    System.out.print(p.unifiedDiff());                 // --- old/Foo.java:2 / +++ new/Foo.java:2 / @@ ...
}

// 2. 規則を書く（ここが自分のプログラム）
for (MemberPair p : diff.pairs()) {
    switch (p.status()) {
        case CHANGED, LEFT_ONLY -> {
            if (p.takeLeft() == Outcome.CONFLICT) {
                System.out.println("手で直す: " + p.key());
            }
        }
        case RIGHT_ONLY -> {
            if (p.name().startsWith("old")) {
                p.drop();
            }
        }
        default -> { }
    }
}

// 3. 結果（right を土台にした全文）と、何をしたかの一覧
Files.writeString(Path.of("out/Foo.java"), diff.result());
System.out.print(diff.report());
```

渡した `left` / `right` は変更しない。操作を 1 つも呼ばなければ `result()` は right と同じ文字列。

## 組（`MemberPair`）

| 口 | 内容 |
|---|---|
| `status()` | `SAME` / `CHANGED` / `LEFT_ONLY` / `RIGHT_ONLY` |
| `kind()` | `METHOD` / `CONSTRUCTOR` / `FIELD` |
| `key()` | `Foo#calc(int,String)`、`Foo#<init>(int)`、`Outer.Inner#total` |
| `className()` / `name()` | 囲んでいるクラス（入れ子は `Outer.Inner`）／名前 |
| `leftText()` / `rightText()` | 記述（直前に続くコメントから末尾まで。字下げは取り除いてある） |
| `leftLine()` / `rightLine()` | ファイルでの開始行 |
| `sameText()` | コメントや空白まで同じか |
| `unifiedDiff()` / `deltas()` | unified diff の文字列／java-diff-utils の `AbstractDelta` の一覧 |
| `regions()` | この組の right 側にかかっている禁止領域 |
| `takeLeft()` / `takeLeft(rule)` | left の定義を採る（LEFT_ONLY なら right へ足す） |
| `drop()` | right から消す |
| `keepRight()` | 呼んだ操作を取り消す |
| `preview()` | `takeLeft()` したらどうなるか（決めずに見る。何もしない場合は null） |
| `outcome()` / `notes()` | 最後の操作の結果と説明 |

組にする決まり:

- 対象は名前のあるクラス（インターフェース、enum、record、入れ子を含む）のメソッド・コンストラクタ・フィールド。
  無名クラスやメソッドの中のクラスのメンバーは、それを含む外側のメンバーの一部として扱う。
- メソッドは「クラス + 名前 + 仮引数の型の並び」で組にする（オーバーロードは別の組）。仮引数の名前は見ない。
- フィールドは「クラス + 名前」。`int a, b;` は 1 つの宣言として扱い、名前のどれかが一致すれば組にする。
- 並びは right に出てくる順。left にしかないものは、left で直前にあるメンバーの組の後ろ。
- `SAME` は、空白・改行・コメント以外の字句が同じ、という意味（コメントだけ違うものは `SAME` で `sameText()` が false）。
  テキストブロック（`"""`）は、内容の外側の字下げを除いて比べる。
- 差分は、left の字下げの単位（タブ／空白）を right に合わせてから取る。

## 結果の種類（`Outcome`）

| 値 | 意味 |
|---|---|
| `TAKEN` | そのまま行った（置き換えた／足した／消した） |
| `MERGED` | right の禁止領域を残し、それ以外を left の内容にした |
| `PROTECTED` | 禁止領域に守られているので何もしなかった（right のまま） |
| `CONFLICT` | 禁止領域の置き場所が決められないので何もしなかった（right のまま） |

## マージの禁止領域

right に次の行コメントの対があると、その間（印の行を含む）は right の記述のまま守る。

```java
// ADD開始 <K-12>
audit(a);
// ADD終了 <K-12>
```

- 種類は `ADD` / `MOD` / `DEL`。番号は `<` と `>` の間の任意の文字（英字・ハイフンなども可）。空白の入れ方は自由。
- 同じ種類・同じ番号の「開始」と「終了」を対にする。入れ子にできる。
  対にならない印は領域にせず、`unmatchedMarkers()` と `report()` に出す。
- 印になるのは行コメントだけ。文字列やブロックコメントの中に書かれたものは印にしない。
- right の領域は「left の内容で上書きしてはいけないもの」。left の領域（`leftRegions()`）は「必ず残すもの」。
  両方がぶつかるときは left を優先する（下の「left の禁止領域」）。

領域と操作の関係:

| 状況 | `takeLeft()` | `drop()` |
|---|---|---|
| 領域がメンバーの中に収まっている | `MERGED`（下の手順）または `CONFLICT` | `PROTECTED` |
| 領域がメンバーをまるごと含む／メンバーの外まで続く | `PROTECTED` | `PROTECTED` |
| LEFT_ONLY を足す先のクラスが、まるごと領域の中 | `PROTECTED` | — |
| LEFT_ONLY を足す位置が領域の中 | 領域の終わりの後ろへずらして `TAKEN` | — |

`MERGED` の手順: right から領域の行を抜く → 残りと left の差分を取る → 領域ごとに left の記述の中の置き場所を決める
→ 領域の行を right に書かれたまま差し込む。

### left の禁止領域

left の領域は、left を採るときに必ずそのまま残す。right の領域とぶつかるときは left を優先し、right の領域は採らない。
採らなかった right の領域は、中身ごと `notes()` と `report()` に出る。

| 状況 | 結果 |
|---|---|
| 同じ種類・番号の領域が両方にある | left の領域を使う（前後の行が変わっていてもよい。規則には聞かない） |
| 番号は違うが、right の領域を置く場所に left の領域がある | left の領域を残し、right の領域は採らない（規則には聞かない） |
| 番号が違い、場所も違う | 両方残る |
| right の領域がメンバーをまるごと含み、left のメンバーに領域がある | left を採る（`TAKEN`。right の領域の印は外側に残る） |
| LEFT_ONLY を足す先のクラスがまるごと right の領域の中で、left のメンバーに領域がある | 足す（`TAKEN`） |
| right の領域がメンバーの途中から外まで続いている | `PROTECTED`（印の対が壊れるので、left に領域があっても採らない） |

- left に領域が 1 つもないメンバーは、今までどおり right の領域を守る。
- left のメンバーを**外から囲む**領域の印（メンバーの外にある行）は、メンバーと一緒には移らない。

### 置き場所の規則

置き場所は規則（`RegionRule`）が決める。規則には、領域 1 つごとに次の状況（`Place`）が渡る。

| 口 | 内容 |
|---|---|
| `region()` | 領域（`kind()`、`id()`、`lines()`、`startLine()`、`endLine()`） |
| `anchoredBefore()` | 領域の直前の行が left と right で同じ |
| `anchoredAfter()` | 領域の直後の行が left と right で同じ |
| `leftOnlyLines()` | その位置にある left だけの行（なければ空） |

返す値（`Placement`）:

| 値 | 意味 |
|---|---|
| `HERE` | その位置に置く（left だけの行があれば、その前） |
| `BEFORE_LEFT_LINES` / `AFTER_LEFT_LINES` | left だけの行の前／後ろに置く |
| `REPLACE_LEFT_LINES` | left だけの行を捨てて、領域を置く |
| `DROP_REGION` | 領域を捨てる（禁止領域を守らないことになる） |
| `CONFLICT` | このメンバーは何もしない |

既定の規則（`RegionRule.DEFAULT`）:

- その位置に left だけの行がなければ `HERE`。
- left だけの行があり、前後の行がどちらも同じなら、`MOD` / `DEL` は `REPLACE_LEFT_LINES`（left の行は採らず、`notes()` と `report()` に出す）、`ADD` は `CONFLICT`。
- それ以外（前後の行がどちらも変わっていて、left だけの行がある）は `CONFLICT`。

自分の規則は、組ごとに渡すか、全体の既定にする。

```java
p.takeLeft(place -> {
    if (place.leftOnlyLines().isEmpty()) {
        return Placement.HERE;
    }
    return place.region().kind() == RegionKind.ADD ? Placement.AFTER_LEFT_LINES : Placement.REPLACE_LEFT_LINES;
});

MemberDiff diff = MemberDiff.of(left, right, Options.defaults().regionRule(myRule));
```

## コメントの扱い

- メンバーの直前に続くコメント（Javadoc など）と、メンバーの中のコメントは、メンバーと一緒に動く。
- メンバーの外のコメント（空行で離れたコメント、行末コメント、クラスの先頭のコメントなど）は、常に right のまま。
- 禁止領域の印の行は、メンバーの直前に続くコメントには含めない。
- `drop()` は、メンバーの範囲（直前に続くコメントから末尾まで）ちょうどを消す。
- import、package、クラスの宣言そのもの、enum の定数は触らない（常に right のまま）。

## 手動マージの調査（`MergeReview`）

`CONFLICT` を手で直したあと、その結果が差分のかたまりごとに left と right のどちらを選んだかを調べる。

```java
MergeReview review = MergeReview.of(left, right, JavaSource.parse(Path.of("merged/Foo.java")));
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
- かたまりは left と right の行の差分 1 つ。前後の同じ行をマージした結果の中で探し、その間をそのかたまりに当たる行とする。
  隣の行がマージした結果にないときは、範囲を外側へ広げて比べる（`widened()` が true）。
- 判定（`choice()`）:

| 値 | 意味 |
|---|---|
| `LEFT` / `RIGHT` | その側と行がそのまま一致（`exact()` もその値）、または類似度がその側のほうがはっきり高い |
| `BOTH` | left の行と right の行が、両方そのまま入っている |
| `NEITHER` | どちらとの類似度も低い（既定 0.2 未満） |
| `UNCLEAR` | 類似度の差が小さい（既定 0.1 未満）。人が見るべきかたまり |

- しきい値は `Options.defaults().thresholds(0.2, 0.1)` で変える。
- かたまりの外（left と right で同じ行）を手で書き換えた場合は、調査の対象にならない。

### フォルダーをまとめて調べる（`FolderReview`）

手動でマージしたファイルを 1 つのフォルダーに置いておき、まとめて調べる。読むだけで、どのファイルも書き換えない。

```powershell
./jmerge/review.ps1 C:\work\old C:\work\new C:\work\merged --csv=C:\work\review.csv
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
ファイル 1（調べられない 0）、メンバー 1、かたまり 2
LEFT 1 / RIGHT 0 / BOTH 0 / NEITHER 1 / UNCLEAR 0、範囲を広げて比較 0
人が見る所（NEITHER、UNCLEAR、範囲を広げて比較）:
  Foo.java:6  Foo#calc(int)  NEITHER  left=0.00 right=0.00
```

- 手動マージのフォルダーの中の `.java` を全部調べる（下のフォルダーも見る）。
- 対応する left / right のファイルは、それぞれのフォルダーの下から**同じファイル名**で探す。
  同じ名前が複数あるときは、`package` が同じものを選ぶ。それでも 1 つに決まらなければ、そのファイルは「調べられない」として理由を出す。
- 手動マージのフォルダーが left や right のフォルダーの中にあっても、その中は探す対象にしない。
- 類似度の語の重み（idf）は、見つかった left と right のファイル全部のメンバーから計算する
  （1 ファイルずつ調べるより、珍しい語とありふれた語の差がはっきり出る）。

| 指定 | 内容 |
|---|---|
| `--encoding=MS932` | ファイルの文字コード（既定は UTF-8） |
| `--csv=出力先.csv` | かたまり 1 つを 1 行にした CSV を書き出す（Excel で開けるよう BOM つき UTF-8） |
| `--low=0.2` / `--margin=0.1` | `NEITHER` / `UNCLEAR` のしきい値 |
| `--comments` | コメントの中の単語も語にする |

CSV の列: `file, member, leftLine, rightLine, mergedLine, choice, exact, leftScore, rightScore, widened, problem`

プログラムからも使える。

```java
FolderReview review = FolderReview.of(Path.of("old"), Path.of("new"), Path.of("merged"));
for (FolderReview.FileReview f : review.files()) {
    if (f.review() == null) {
        System.out.println(f.merged() + ": " + f.problem());
    }
}
review.counts();   // 判定ごとのかたまりの数
review.report();
review.csv();
```

### 類似度（`Similarity`）

TF-IDF とコサイン類似度を、ライブラリを使わずに計算している。

- 語は Java の字句（識別子、予約語、リテラル、演算子）。かっこ・セミコロン・カンマ・ピリオドは語にしない。
  コメントは既定で語にしない（`Options.commentsAsTerms(true)` で、コメントの中の単語も語にする）。
- 文書は left と right のメンバー 1 つずつ。`idf = ln((1 + 文書数) / (1 + その語を含む文書数)) + 1`。
- 単独でも使える: `Similarity.tfidf(left, right).score("a(x);", "a(y);")`、`idf("x")`。

## 設定（`Options`）

| 口 | 既定 | 内容 |
|---|---|---|
| `names(left, right)` | `left` / `right` | unified diff と報告に出す名前 |
| `context(n)` | 3 | unified diff で、違いの前後に出す行数 |
| `algorithm(a)` | `MYERS` | 行の差分の方式。`MYERS_LINEAR_SPACE` はメモリを抑えた版 |
| `regionRule(rule)` | `RegionRule.DEFAULT` | 禁止領域の置き場所の規則 |
| `thresholds(low, margin)` | 0.2 / 0.1 | `NEITHER` と `UNCLEAR` のしきい値 |
| `commentsAsTerms(b)` | false | 類似度の語にコメントの単語を含める |

java-diff-utils の本体 jar に入っている差分の方式は Myers 法の 2 種類だけ（histogram 法は別モジュールで、JGit が要る）。

## 対象外

- 同じ行に複数のメンバーが書かれているソース。
- 引数の型の書き方が違うだけのメソッド（`List<String>` と `java.util.List<String>` など）は別のメソッドとして扱う。
- 名前を変えたメンバーの追跡（片方にしかないもの 2 つとして出る）。
- テキストブロックを含むメンバーを採るとき、字下げは行ごとに right に合わせて付け直す（値は変わらない）。

## ビルドとテスト

```powershell
./jmerge/build.ps1
```

```powershell
./jmerge/test.ps1
```

Gradle なら、ルートのフォルダーで `./gradlew :jmerge:build`（jar は `jmerge/build/libs/jmerge-1.0.jar`）。
JDK 8 以上でビルドできる。

スクリプトでは `jedit` を先にビルドしてから `jmerge` をビルドする。クラスパスは
`jmerge\build\classes;build\classes;lib\*;jmerge\lib\*`。

## 構成

| ファイル | 役割 |
|---|---|
| `MemberDiff` | 組分け、`result()`、`report()` |
| `MemberPair` | 組 1 つ。差分、`takeLeft` / `drop`、禁止領域を残すマージ |
| `Member` / `Lines` / `Regions` | メンバーの切り出し、行の差分、印の読み取り（内部用） |
| `Region` / `Marker` / `RegionKind` | 禁止領域と印 |
| `RegionRule` / `Place` / `Placement` | 置き場所の規則 |
| `MergeReview` / `MemberReview` / `HunkChoice` / `Choice` | 手動マージの調査 |
| `FolderReview` | フォルダーをまとめて調べる（`review.ps1` の本体） |
| `Similarity` | TF-IDF |
| `Options` / `Status` / `Kind` / `Outcome` | 設定と列挙 |
