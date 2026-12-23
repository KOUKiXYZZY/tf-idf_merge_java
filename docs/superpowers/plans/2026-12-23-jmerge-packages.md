# jmerge のクラスをパッケージに分ける Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `jmerge` の 17 クラスのうち 16 個を、`jmerge.diff`、`jmerge.region`、`jmerge.review` に移す。動きは変えない。

**Architecture:** ファイルを `git mv` で移し、`package` 文と import を直す。パッケージをまたぐことで見えなくなったメンバーだけ `public` にする。
処理の中身には触らない。`Options` は `jmerge` に残す。

**Tech Stack:** Java 8 の文法と API、Gradle 8.14.3（`sh ./gradlew <タスク> --offline -q`）、java-diff-utils、Lombok。

**Spec:** `docs/superpowers/specs/2026-12-23-jmerge-packages-design.md`

## Global Constraints

- 処理の中身を変えない。変えてよいのは、`package` 文、import、修飾子（`public`）、Javadoc だけ。
- クラス名・メソッド名は変えない。`jedit` 以下のソースは変えない。
- 公開範囲は、コンパイルが通るのに必要なものだけ広げる。`public` にした内部用のメンバーとクラスには、
  Javadoc の 1 行目を「内部用。」で始め、続けて何のメンバーかを書く（もとの説明があればそのまま続ける）。
- テストの名前、期待、件数は変えない: astTests 829、editTests 548、mergeTests 153、resolveTests 235。テストのクラスの場所も変えない。
- `package-info.java` などの新しい `.java` ファイルは足さない（`EditTests` の件数が変わる）。
- ソースは Java 8 の文法と API だけ。依存する jar は増やさない。
- import は今の書き方に合わせる: 1 クラスずつ書き、まとまりの中は名前の順。ワイルドカードは使わない。
- コメントと文書は日本語。

## Review Focus

設計メモが暗に求めているが、既存のテストだけでは確かめられないこと。かっこ内の手順で確かめる。

1. 移す途中で処理の中身が変わっていないこと（Task 1 Step 6 の差分の絞り込み）。
2. 必要以上に公開範囲を広げていないこと: `public` にしたものが、実際に別のパッケージから使われていること（Task 1 Step 6）。
3. `./gradlew review` が、移す前と同じ出力を出すこと（Task 1 Step 5。テストは `FolderReview.main` を通らない）。
4. `java -cp ... jmerge.review.FolderReview` で直接起動できること（Task 1 Step 5）。
5. Java 8 の API だけでコンパイルできること（Task 1 Step 5 の `--release 8`）。

---

### Task 1: クラスを移して、公開範囲とビルドの設定を合わせる

**Files:**
- Move: `src/main/java/jmerge/` の 16 ファイル → `src/main/java/jmerge/diff/`（6）、`region/`（4）、`review/`（6）。割り当ては Step 2 のとおり。
- Modify: `src/main/java/jmerge/Options.java`（修飾子と Javadoc だけ）、`src/test/java/jmerge/MergeTests.java`（import だけ）、
  `build.gradle`（`review` タスクの `mainClass`）
- Test: 既存の 4 つのテスト

**Interfaces:**
- Consumes: なし。
- Produces: 設計メモ「分け方」のパッケージ。クラス名とメソッドは今のまま。

- [ ] **Step 1: 基準を記録する**

```bash
sh ./gradlew build --offline -q 2>&1 | grep -v "^Picked up"      # 829 / 548 / 153 / 235、4 つとも ALL PASSED
sh ./gradlew review --offline -q --args="<left> <right> <merged>" > <scratch>/review-before.txt 2>&1
```

`review` に渡す 3 つのフォルダーは、`samples/` か `MergeTests` の入力から、違いのあるファイルを 2 つ以上含むものを作業用フォルダーに用意する。
引数なしで起動したときの出力（使い方の表示）も `<scratch>/usage-before.txt` に取る。

- [ ] **Step 2: ファイルを移して、`package` 文を直す**

```bash
cd src/main/java/jmerge && mkdir -p diff region review
for n in MemberDiff MemberPair Kind Status Member Lines; do git mv $n.java diff/; done
for n in Region RegionKind Marker Regions; do git mv $n.java region/; done
for n in MergeReview FolderReview MemberReview HunkChoice Choice Similarity; do git mv $n.java review/; done
```

移した各ファイルの `package jmerge;` を新しいパッケージに変える。`src`、`build.gradle` の中の完全修飾名（`jmerge.FolderReview` など）を新しい名前に変える
（`build.gradle` の `jmerge.MergeTests` はテストのクラスなので変えない）。

Expected: `jmerge` 直下に 1（`Options.java`）、`diff` に 6、`region` に 4、`review` に 6。

- [ ] **Step 3: import を足す**

コンパイルして、`cannot find symbol ... class X`（X が `jmerge` の 17 クラスのどれか）が出たファイルに、その 1 クラスの import を足す。
出なくなるまで繰り返す。本体を先に、次にテスト。

- [ ] **Step 4: 公開範囲を広げる**

コンパイルして、`is not public in ...; cannot be accessed from outside package` が出たクラスとメンバーを `public` にし、Javadoc を Global Constraints のとおりにする。
出なくなるまで繰り返す。アクセスのエラーが元で出ている別のエラー（メソッド参照の型が合わない、など）は、公開範囲を直せば消える。
消えないものがあれば、処理を書き換えずに済む直し方（修飾子）を探す。

- [ ] **Step 5: 通ることを確かめる**

```bash
sh ./gradlew build --offline -q 2>&1 | grep -v "^Picked up"
```

Expected: `829 passed, 0 failed`、`548 passed, 0 failed`、`153 passed, 0 failed`、`235 passed, 0 failed`、4 つとも `ALL PASSED`、終了コード 0。

```bash
sh ./gradlew review --offline -q --args="<left> <right> <merged>" 2>&1 | diff <scratch>/review-before.txt -
```

Expected: 差分なし。引数なしの出力も `usage-before.txt` と比べる。使い方の表示にクラス名が出ているなら、新しい名前になっていること（それ以外は差分なし）。

```bash
java -cp "build/classes/java/main:$(ls lib/*.jar | tr '\n' ':')" jmerge.review.FolderReview <left> <right> <merged> | diff <scratch>/review-before.txt -
```

Expected: 差分なし。

```bash
find src/main/java src/generated/java -name '*.java' > <scratch>/main.txt
javac --release 8 -encoding UTF-8 -Xlint:-options -proc:full -cp "$(ls lib/*.jar | tr '\n' ':')" \
      -processorpath lib/lombok-1.18.34.jar -d <scratch>/rel8 @<scratch>/main.txt
```

Expected: エラーなし（終了コード 0）。

- [ ] **Step 6: 変えてよいものだけが変わったことを確かめる**

```bash
git add -A src build.gradle
git diff --cached -M --stat | tail -1                         # 16 個が rename として出ること
git diff --cached -M -U0 -- src | grep -E '^[-+]' | grep -v '^[-+][-+]' \
  | grep -vE '^[-+]\s*(package jmerge[a-z.]*;|import [a-zA-Z0-9_.]+;)?\s*$' > <scratch>/residual.txt
```

`residual.txt` に残る行を全部読む。残ってよいのは、修飾子だけが変わった行と Javadoc だけ。それ以外が 1 行でもあれば、元に戻して直す。
`public` にしたものを 1 つずつ、別のパッケージから使っている所が実際にあることを `grep` で確かめる。使われていないものは元に戻す。
`git diff --cached --stat -- src/main/java/jedit src/generated` が空であること。

- [ ] **Step 7: コミット**

```bash
git commit -m "refactor: jmerge のクラスを diff / region / review のパッケージに分ける"
```

### Task 2: 文書を合わせる

**Files:**
- Modify: `docs/jmerge.md`、`README.md`

- [ ] **Step 1: `docs/jmerge.md` の「使い方」の最初の例の前に、パッケージの表と import の例を足す**

| パッケージ | 中身 |
|---|---|
| `jmerge` | `Options`（設定） |
| `jmerge.diff` | 比較とマージ: `MemberDiff`、`MemberPair`、`Kind`、`Status` |
| `jmerge.region` | マージの禁止領域: `Region`、`RegionKind`、`Marker` |
| `jmerge.review` | 手動マージの調査: `MergeReview`、`FolderReview`、`MemberReview`、`HunkChoice`、`Choice`、`Similarity` |

```java
import jmerge.Options;
import jmerge.diff.MemberDiff;
import jmerge.diff.MemberPair;
```

「補完に『内部用。』と書かれたクラスやメソッドが出るが、ライブラリの中で使うもので、利用者が呼ぶものではない」と 1 行書く。

- [ ] **Step 2: `docs/jmerge.md` の「ビルドとテスト」と「構成」を直す**

- ソースの場所の説明（`src/main/java/jmerge`）に、下に 3 つのフォルダーがあることを書く。
- コマンドの例を `jmerge.review.FolderReview` にする。
- 「構成」の表に「パッケージ」の列を足し、行をパッケージごとに並べる。`Options` と、`Status` / `Kind` は別の行に分ける（パッケージが違う）。

- [ ] **Step 3: `README.md` を合わせる**

- 「メソッド単位の比較とマージ」の「パッケージ `jmerge` にある」を、「パッケージ `jmerge` と、その下の `diff`、`region`、`review` にある」に直す。
- 「構成」の `src/main/java/jmerge/` の行に、下の 3 つのフォルダーを書く。

- [ ] **Step 4: 確かめる**

```bash
grep -rnE "\bjmerge\.(MemberDiff|MemberPair|MergeReview|FolderReview|Similarity|Region|Marker|Kind|Status|Choice|HunkChoice|MemberReview|RegionKind)\b" README.md docs/*.md build.gradle
```

Expected: 出力なし（設計メモと計画書の「前は jmerge.Xxx」の説明は除く）。

```bash
sh ./gradlew build --offline -q 2>&1 | grep -v "^Picked up"      # 件数は Task 1 と同じ
```

- [ ] **Step 5: コミット**

```bash
git add README.md docs/jmerge.md
git commit -m "docs: jmerge のパッケージの分け方を README と説明書に反映"
```
