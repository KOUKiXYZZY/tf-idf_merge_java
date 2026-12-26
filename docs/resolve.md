# 型の解決（`jedit.symbols` / `jedit.resolve`）

呼び出しがどのクラスのどのメソッドを指すか、戻り値の型は何かを調べて、書き換えの条件に使える。
最初に JDK、ライブラリ（jar）、プロジェクトのソースの宣言を SQLite のシンボル表に登録し、それを参照して解決する。
登録のしかたは [symbol.md](symbol.md) に詳しく書いてある。

```java
try (SymbolDb db = SymbolDb.open(Paths.get("symbols.db"))) {
    db.indexJdk();                                             // 動かしている JDK（同じ版なら 2 回目以降は何もしない）
    db.indexJars(Arrays.asList(Paths.get("libs/foo.jar")));            // 依存する jar はまとめて渡す
    db.indexSources(Arrays.asList(Paths.get("src/main/java")));        // ソースのフォルダーもまとめて渡す

    JavaSource src = JavaSource.parse(Paths.get("src/main/java/com/example/App.java"));
    Resolution r = new TypeResolver(db).resolve(src);
    for (CallEdit c : src.calls("calc")) {
        ResolvedMethod m = r.target(c);                        // 解決できなければ null
        if (m != null && m.owner().equals("com.example.Foo") && m.returnType().equals("int")) {
            c.rename("compute");                               // Foo の calc だけを改名
        }
    }
}
```

- `r.target(call)` は呼び出し先の宣言を返す（`owner()`、`name()`、`parameterTypes()`、`returnType()`、`origin()` = JDK / JAR / SOURCE）。`new` ならコンストラクタ。
- `r.typeOf(call)` は式の型。型引数を当てはめたあとの型になる（`list.get(0)` なら `java.lang.String` など）。
- ほかに `r.yobidashiMotoType(call)`、`r.signature(methodEdit)`、`r.reason(call)`（解決できなかった理由）、`r.unresolved()` がある。
- 型は `java.util.Map<java.lang.String, java.util.List<java.lang.Integer>>` の形の文字列。入れ子の型は `java.util.Map.Entry`。

## 制限

- 解決できないときは null（不明）を返し、推測では埋めない。型の一部だけ不明なら、その部分が `?` になる（`new ArrayList<>()` は `java.util.ArrayList<?>`）。
- ラムダ式の仮引数の型は解決しない（`list.forEach(x -> x.foo())` の `x.foo()` は不明。`forEach` 自体は解決できる）。
- 代入先や渡す先の型からの推論はしない。そこに左右される型引数は `?` になる（`List<Object> a = Arrays.asList("x")` の右辺は `java.util.List<?>`）。
- jar を渡していないライブラリのクラスを継承しているクラスでは、継承した可能性のあるメンバーを解決しない（自分で宣言していて型が完全に一致するものだけ解決する）。
- Lombok などが生成するメンバー、ローカルクラス・無名クラスが自分で宣言したメンバーは扱わない。
- jar を入れ替えたら、シンボル表を作り直す（ソース側に書いた型名の解決が古いまま残るため）。ソースは 1 つでも変わると、渡したもの全部を読み直す。

## コマンド

```powershell
./gradlew index --args="symbols.db --jdk --jar C:/path/to/libs --src C:/path/to/src"   # シンボル表を作る（--jar はフォルダーなら中の jar すべて）
./gradlew index --args="symbols.db --show java.util.List#get"                          # シンボル表の中身を見る
./gradlew resolve --args="symbols.db C:/path/to/src"                                   # 解決できた割合と、できなかった理由
./gradlew resolve --args="symbols.db --calls C:/path/to/App.java"                      # 呼び出し 1 つごとの結果（--unresolved なら不明のものだけ）
./gradlew javacCheck --args="symbols.db --cp C:/path/to/libs C:/path/to/src"           # このライブラリの解決結果を javac の結果と比較する（テスト用）
```
