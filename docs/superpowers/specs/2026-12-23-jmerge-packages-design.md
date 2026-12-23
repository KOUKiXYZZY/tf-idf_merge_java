# jmerge のクラスをパッケージに分ける — 設計メモ

2026-12-23

## 目的

`jmerge` パッケージに 17 個のクラスが並んでいて、目当てのクラスを探しにくい。
[構文のクラスのとき](2026-12-22-ast-packages-design.md) と同じく、種類ごとのパッケージに分ける。

- **やること**: クラスの置き場所（パッケージ）を変える。それに必要なだけ、メンバーの公開範囲を広げる。ビルドの設定と文書を合わせる。
- **やらないこと**: 動きを変えること。クラス名・メソッド名を変えること。`jedit` 側を変えること。
- **失敗とみなすこと**: 比較やマージ、調査の結果が 1 文字でも変わる。既存のテストの期待を書き換える。`./gradlew review` が動かなくなる。

## 分け方

| パッケージ | 中身 | 数 |
|---|---|---|
| `jmerge` | 設定 | 1 |
| `jmerge.diff` | メンバー単位の比較とマージ | 6 |
| `jmerge.region` | マージの禁止領域 | 4 |
| `jmerge.review` | 手動マージの調査と類似度 | 6 |

- **`jmerge`**: `Options`（どの機能からも使う）
- **`jmerge.diff`**: `MemberDiff`、`MemberPair`、`Kind`、`Status`、内部の部品の `Member`、`Lines`
- **`jmerge.region`**: `Region`、`RegionKind`、`Marker`、内部の部品の `Regions`
- **`jmerge.review`**: `MergeReview`、`FolderReview`、`MemberReview`、`HunkChoice`、`Choice`、`Similarity`

`Similarity` は、説明書（`docs/jmerge.md`）で「手動マージの調査」の中にあり、使うのも調査だけなので `review` に置く。

使う側はこう変わる。`jedit` のときと違い、公開しているクラスがすべて動くので、import はすべて変わる。

```java
import jmerge.Options;                 // 変わらない
import jmerge.diff.MemberDiff;         // 前は jmerge.MemberDiff
import jmerge.diff.MemberPair;         // 前は jmerge.MemberPair
import jmerge.region.Region;           // 前は jmerge.Region
import jmerge.review.MergeReview;      // 前は jmerge.MergeReview
```

コマンドのクラス名も変わる: `java -cp ... jmerge.FolderReview` は `java -cp ... jmerge.review.FolderReview`。
`./gradlew review --args="..."` は今のまま使える（`build.gradle` の `mainClass` を直す）。

## 検討した案

| 案 | 分け方 | 良い点 | 引き換え |
|---|---|---|---|
| A | `jmerge`（11）と `jmerge.review`（6）の 2 つ | 公開範囲を広げるメンバーが少ない（約 18 個）。比較の import が変わらない | `jmerge` に 11 個が残り、比較と禁止領域が混ざったまま |
| **B（採用）** | 比較・禁止領域・調査に分け、設定だけ `jmerge` に残す | 説明書の章立てと同じ分類で探せる | 広げるメンバーが約 25 個、内部のクラス 3 つが `public` になる。import がすべて変わる |
| C | 何もしない | 変更なし | 探しにくいまま |

B を選んだ理由: 依頼は「しっかり分ける」で、A では半分以上が元の場所に残る。数は、作業用のコピーで実際に移してコンパイルして数えた。

## 公開範囲の決まり

[構文のクラスのとき](2026-12-22-ast-packages-design.md) と同じ。

1. **コンパイルが通るのに必要なものだけ**開く。使われていないものは開かない。
2. `jmerge` には継承の関係がないので、開くときは `public`。
3. `public` にした内部用のメンバーとクラスには、Javadoc の 1 行目に「内部用。」と書き、続けて何のメンバーかを書く
   （もとの説明があればそのまま続ける）。
4. 処理の中身は変えない。変えてよいのは、`package` 文、import、修飾子、Javadoc だけ。

## テスト、ビルド、文書

- テストのクラスは今の場所のまま（`jmerge.MergeTests`）。変えるのは import と、公開範囲が変わったことで必要になる書き方だけ。
  テストの名前、期待、件数は変えない（astTests 829、editTests 548、mergeTests 153、resolveTests 235）。
- `build.gradle`: `review` タスクの `mainClass` を `jmerge.review.FolderReview` にする。
- `docs/jmerge.md`: パッケージの表と import の例を足す。コマンドの例のクラス名と「構成」を直す。
- `README.md`: `jmerge` に触れている所（「メソッド単位の比較とマージ」「構成」）を合わせる。
- `package-info.java` は足さない（`EditTests` はソースのファイルをすべて読むので、件数が変わる）。

## 実装する人に任せること

- 開くメンバーの具体的な一覧（コンパイラが教えてくれる）。
