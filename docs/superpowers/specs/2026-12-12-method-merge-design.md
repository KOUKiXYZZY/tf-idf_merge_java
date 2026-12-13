# メソッド単位のマージ（jmerge）設計メモ

## 目的

2 つの Java ソース（left と right）を、行ではなくメソッド単位で比べてマージする。
クラスをメソッド・コンストラクタ・フィールドに分け、一致するものどうしを組にし、組ごとに差分を出す。
どちらを採るかの規則は、使う人が自分でプログラムする。そのための部品を提供する。
マージで書き換えてはいけない「禁止領域」を守る。
規則で決められなかった所（CONFLICT）は人が手でマージし、その結果が left と right のどちらを採ったかを、
差分のかたまりごとに調べられるようにする（Rule-Based Merge の規則を育てる材料にする）。

## やらないこと

- どちらを採るかの規則そのもの（使う人が書く）。
- 3 つのソース（共通の元と 2 つの変更）によるマージ。
- メンバー以外（import、クラスの宣言の行、初期化ブロック、enum の定数、record の成分）の比較とマージ。
- 片方にしかないクラスをまるごと足すこと。
- 名前や引数の型を変えたメソッドの対応づけ（別のメソッドとして、LEFT_ONLY と RIGHT_ONLY で出る）。
- 手動マージの結果から規則を自動で作ること（どちらを採ったかを出す所まで）。
- 禁止領域の中身の検査（ADD / MOD / DEL の種類に合った内容かどうか）。

## 作り方

- 置き場所: このフォルダの中の別プロジェクト `jmerge/`（パッケージ `jmerge`、自分の `build.ps1` / `test.ps1` / `lib`）。
  `jedit` はライブラリとして参照する。`jedit` には、宣言の範囲（直前のコメントから末尾まで）の記述と行を取る口、
  宣言を置き換える口を足すだけにする。
- 規則の書き方（検討した 3 案）: A. 組の一覧を渡し、組ごとに操作を呼んでもらう（**採用**） /
  B. 判断を関数で渡す / C. 差分だけ作り、反映は使う人が `copy` などを呼ぶ。
- 差分のアルゴリズム（検討した 3 案）: difflib の移植 / Myers 法 / histogram 法。
  ライブラリ **java-diff-utils 4.18** を使う（Myers 法。`Options.algorithm` で、メモリを抑えた版の Myers 法に切り替え可）。
  実装時の訂正: histogram 法は java-diff-utils の本体 jar には入っておらず（別モジュールで JGit が要る）、選べるのは Myers 法の 2 種類。
- 禁止領域を含むメソッド（検討した 3 案）: 1. メソッドごと守る / 2. 領域の中だけ守り、外側は left の内容にする（**採用**） /
  3. 情報だけ出して止めない。

## API

```java
JavaSource left  = JavaSource.parse(Path.of("old/Foo.java"));
JavaSource right = JavaSource.parse(Path.of("new/Foo.java"));

MemberDiff diff = MemberDiff.of(left, right);
for (MemberPair p : diff.pairs()) {
    switch (p.status()) {                          // SAME / CHANGED / LEFT_ONLY / RIGHT_ONLY
        case CHANGED -> {
            System.out.println(p.unifiedDiff());
            if (p.name().startsWith("get")) {      // ここが使う人の規則
                Outcome o = p.takeLeft();          // TAKEN / MERGED / PROTECTED / CONFLICT
            }
        }
        case LEFT_ONLY  -> p.takeLeft();           // right に足す
        case RIGHT_ONLY -> p.drop();               // right から消す
        case SAME       -> { }
    }
}
Files.writeString(Path.of("merged/Foo.java"), diff.result());   // right を土台にした結果
```

`MemberDiff`:

- `of(left, right)` / `of(left, right, Options)` — Options: 差分の方式（MYERS / HISTOGRAM）、unified diff の前後の行数（既定 3）、
  見出しに出す名前（既定 "left" / "right"）。
- `pairs()` — 組の一覧。right に出てくる順。LEFT_ONLY は、left で直前にあるメンバーの組の後ろ。
- `regions()` / `unmatchedMarkers()` — right の禁止領域の一覧と、対にならなかった印。left 側は `leftRegions()`。
- `result()` — 呼ばれた操作を反映した、right を土台にした結果。操作がなければ right と同じ文字列。
- `report()` — 組ごとの状態と、行った操作・その結果の一覧（文字列）。

`MemberPair`:

- `status()`、`kind()`（METHOD / CONSTRUCTOR / FIELD）、`className()`（`Outer.Inner`）、`name()`、`key()`（`Foo#calc(int,String)`）。
- `left()` / `right()` — `jedit` の `MethodEdit` か `FieldEdit`（ない側は null）。`leftText()` / `rightText()`、`leftLine()` / `rightLine()`。
- `sameText()` — 記述が空白やコメントまで完全に同じか。
- `unifiedDiff()` — unified diff の文字列（SAME や片方だけなら空）。`deltas()` — java-diff-utils の差分の一覧。
- `regions()` — この組の right 側にかかっている禁止領域。`leftRegions()` — left 側。
- `takeLeft()` — left の定義を採る。`drop()` — right から消す。どちらも `Outcome` を返す。何も呼ばなければ right のまま。
- `preview()` — `takeLeft()` を呼んだらこの組の記述がどうなるか（呼ばずに確かめる）。CONFLICT なら null。

禁止領域の置き場所の規則（`takeLeft` に渡す。渡さなければ下の「禁止領域」の既定の規則）:

```java
Outcome o = p.takeLeft(place -> {
    Region r = place.region();                       // kind() = ADD / MOD / DEL、id()、lines()
    if (place.anchoredBefore() || place.anchoredAfter()) {
        if (place.leftOnlyLines().isEmpty()) return Placement.HERE;
        return r.kind() == RegionKind.ADD ? Placement.AFTER_LEFT_LINES : Placement.REPLACE_LEFT_LINES;
    }
    return Placement.CONFLICT;
});
```

- `Placement`: `HERE`、`BEFORE_LEFT_LINES`、`AFTER_LEFT_LINES`、`REPLACE_LEFT_LINES`、`DROP_REGION`、`CONFLICT`。
- `Options.regionRule(rule)` で、すべての組の既定にできる。

手動マージの結果の調査:

```java
MergeReview review = MergeReview.of(left, right, merged);     // merged = 人が手でマージした結果
for (MemberReview m : review.members()) {                     // left と right で違っていたメンバー
    for (HunkChoice h : m.hunks()) {                          // 差分のかたまり 1 つ
        h.leftLines(); h.rightLines(); h.mergedLines();
        h.exact();                                            // LEFT / RIGHT / BOTH / null（そのままの一致がない）
        h.leftScore(); h.rightScore();                        // TF-IDF のコサイン類似度（0〜1）
        h.choice();                                           // LEFT / RIGHT / BOTH / NEITHER / UNCLEAR
    }
}
System.out.println(review.report());
```

## 決まり

### 組にする

- 鍵: メソッドは クラス名 + 名前 + 仮引数の型の並び、コンストラクタは クラス名 + 仮引数の型の並び、フィールドは クラス名 + 名前。
  型は書かれたままの文字列（空白は無視）。入れ子のクラスは `Outer.Inner`。無名クラス・ローカルクラスのメンバーは対象外。
- `int a, b;` は宣言 1 つで 1 つの組。どれかの名前が共通なら組にする。
- 1 つ分の範囲は、直前に空行なしで続くコメント・Javadoc・アノテーション・修飾子から、本体の `}` または `;` まで。

### 比べる

- 禁止領域の印の行は、メンバーの「直前に続くコメント」に含めない（印がメンバーと一緒に消えたり入れ替わったりしないように）。
- メンバーの外のコメント（ファイルの先頭、空行で離れたコメント、宣言の後ろの行末コメント）は比べず、常に right のまま。
  `drop()` はメンバーの範囲ちょうどだけを消す（`jedit` の `remove()` と違い、空行で離れた上のコメントは残す）。
- SAME: 空白・改行・コメント以外（トークン）が同じ。コメントだけ違うものは SAME（`sameText()` は false）。
- 差分: 両方の記述から先頭行の字下げぶんと行末の空白を取り除いて行に分け、行の差分を取る。
  見出しは `--- left/Foo.java:12` / `+++ right/Foo.java:15` の形（名前と、ファイルでの開始行）。

### 禁止領域

- 印は行コメント。`// ADD開始 <番号>` 〜 `// ADD終了 <番号>`、同じく `MOD`、`DEL`。
  `//` の後ろと `開始`・`終了` の後ろの空白は自由。番号は `<` と `>` の間の文字そのまま（`>` 以外なら何でも）。
- 同じ種類・同じ番号の開始と終了を対にする。入れ子も対にする。対にならない印は `unmatchedMarkers()` に出し、領域としては扱わない。
- 領域は、開始の印の行から終了の印の行まで（印の行を含む）。
- 守るのは right（結果の土台）の領域。left の領域は、left の記述の一部として扱う（採ればそのまま入る）。

`takeLeft()` の結果（`Outcome`）:

- **TAKEN** — right 側に禁止領域がない。left の記述で置き換えた（LEFT_ONLY なら足した）。字下げと改行コードは right に合わせる。
- **MERGED** — right 側のメソッドの中に禁止領域がある。領域の行はそのまま残し、それ以外を left の内容にした（下の手順）。
- **PROTECTED** — メソッド全体が禁止領域の中にある（領域がメソッドをまるごと挟んでいる、またはメソッドの外から中へまたがっている）。何もしない。
- **CONFLICT** — 禁止領域の置き場所が決められない。何もしない（right のまま）。理由は `report()` に出る。

`drop()` の結果: 禁止領域がかかっていなければ TAKEN（消した）、かかっていれば PROTECTED（何もしない）。

MERGED の手順（メソッドの中に領域があるとき）:

1. right の記述から領域の行を抜き、抜いた位置を覚える。left に同じ種類・同じ番号の領域があれば、left からも抜く（right のものを使う）。
2. 抜いた right と left の行の差分を取る。
3. 領域ごとに、left の中での置き場所を決める:
   - 領域の直前の行が両方で同じなら、left のその行の直後。そうでなく、直後の行が両方で同じなら、left のその行の直前。
   - ただし、前後が同じ行なのに、その位置に left だけの行がある場合:
     MOD と DEL は、領域がその行を置き換えたものとみなして left の行を捨てる（捨てた行は `report()` に出す）。
     ADD は、領域と left の行のどちらが先か決められないので CONFLICT。
   - 領域の前後の行がどちらも変わっている場合は CONFLICT。ただし left 側に対応する行が 1 行もなければ、その位置に置く。
4. left の行に、領域の行を元の記述のまま差し込む（領域の中の字下げは変えない）。

LEFT_ONLY を足す位置が right の禁止領域の中になるときは、その領域の終わりの後ろにずらす。

### 手動マージの結果の調査（MergeReview）

- 対象は、left と right の両方にあって違っていたメンバーのうち、merged にも同じ鍵であるもの。
- かたまり: left と right の行の差分 1 つ（left 側の行と right 側の行。片方が 0 行のこともある）。
- merged の中の対応する範囲: かたまりの前後にある「両方で同じ行」を merged の中で探し、その間を取る。
  すぐ前後の行が merged にないときは、さらに外側の同じ行まで広げる（広げたことは `h.widened()` で分かる）。
- 判定の順:
  1. そのままの一致（行末の空白と字下げを除いて比べる）: left の行と同じなら LEFT、right と同じなら RIGHT、
     両方を並べたもの（どちらの順でも）と同じなら BOTH。
  2. 一致しなければ TF-IDF で left・right それぞれとの類似度を出し、高いほうを `choice()` にする。
     どちらも低い（既定 0.2 未満）なら NEITHER、差が小さい（既定 0.1 未満）なら UNCLEAR。しきい値は Options で変えられる。
- TF-IDF:
  - 語は Java の字句（識別子、リテラル、キーワード、演算子）。ANTLR の字句解析で切る。コメントは既定では含めない（Options で含められる）。
  - 文書の全体は、left と right の全メンバー（1 メンバー = 1 文書）。IDF は ln((1+N)/(1+df)) + 1（どの語も 0 にならない形）。
  - 類似度はコサイン類似度。片方が 0 語なら 0。
  - 自前で実装する（ライブラリは使わない）。`Similarity.tfidf(left, right).score(a, b)` として単独でも使える。

## 確かめ方

- `jmerge` のテスト（依存なしの main、期待する文字列との完全一致）: 組分け（並び順の違い、オーバーロード、入れ子、フィールド）、
  SAME とコメントだけの違い、unified diff の形、TAKEN / MERGED / PROTECTED / CONFLICT のそれぞれ、
  印の読み取り（空白の違い、番号の文字、入れ子、対にならない印）、MOD・DEL で left の行を捨てる場合、ADD の衝突、
  操作なしで right と同じ文字列になること、結果が Java として読めること。
- MergeReview: left そのまま・right そのまま・両方・混ぜた・書き直した、の各かたまりの判定、前後の行がないときの広げ方、
  TF-IDF の値（手計算した小さな例と一致すること）。
- 実ファイル: 同じファイルどうしで全部 SAME になること、メンバーを並べ替えたものとで全部 SAME になること、
  全部 `takeLeft()` した結果が Java として読め、left とトークンで同じメンバーになること。
