package jedit.resolve;

import jedit.Compat;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.symbols.SymbolDb;

/**
 * シンボル表を使ってソースを解き、どれだけ解決できたかを表示するコマンド。
 *
 * 引数: <シンボル表のファイル> [--calls] <.java またはフォルダ>...
 * --calls を付けると、呼び出し 1 つごとに結果を表示する。--unresolved なら、解決できなかったものだけ。
 */
public final class ResolveTool {
    private static final PrintStream OUT = Compat.utf8(System.out);

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            OUT.println("usage: <symbols.db> [--calls|--unresolved] <.java|dir>...");
            return;
        }
        boolean showCalls = false;
        boolean showUnresolved = false;
        List<Path> files = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--calls")) {
                showCalls = true;
            } else if (args[i].equals("--unresolved")) {
                showUnresolved = true;
            } else {
                files.addAll(javaFiles(java.nio.file.Paths.get(args[i])));
            }
        }
        int total = 0;
        int resolved = 0;
        int failedFiles = 0;
        Map<String, Integer> reasons = new TreeMap<>();
        Map<String, Integer> origins = new LinkedHashMap<>();
        long start = System.nanoTime();
        try (SymbolDb db = SymbolDb.open(java.nio.file.Paths.get(args[0]))) {
            TypeResolver resolver = new TypeResolver(db);
            for (Path file : files) {
                JavaSource source;
                try {
                    source = JavaSource.parse(file);
                } catch (RuntimeException e) {
                    failedFiles++;
                    continue;
                }
                Resolution r = resolver.resolve(source);
                List<CallEdit> calls = new ArrayList<>(source.calls());
                calls.addAll(source.creations());
                for (CallEdit call : calls) {
                    ResolvedMethod target = r.target(call);
                    String reason = r.reason(call);
                    if (target == null && reason == null) {
                        continue; // インターフェースの無名クラスの生成など、呼び出し先がないもの
                    }
                    total++;
                    if (target != null) {
                        resolved++;
                        origins.merge(target.origin(), 1, Integer::sum);
                    } else {
                        reasons.merge(reason, 1, Integer::sum);
                    }
                    if (showCalls || (showUnresolved && target == null)) {
                        OUT.printf("%s:%d  %s%n    -> %s%n", file.getFileName(), call.line(), call.text(),
                                target != null ? target + "   式の型: " + r.typeOf(call) : "不明（" + reason + "）");
                    }
                }
            }
        }
        OUT.printf("ファイル %d 個（読めなかったもの %d 個）、%.1f 秒%n", files.size(), failedFiles,
                (System.nanoTime() - start) / 1e9);
        OUT.printf("呼び出し %d か所のうち、解決 %d か所（%.1f%%）%n", total, resolved,
                total == 0 ? 0.0 : 100.0 * resolved / total);
        origins.forEach((origin, count) -> OUT.printf("  呼び出し先が %s: %d%n", origin, count));
        OUT.println("解決できなかった理由:");
        reasons.forEach((reason, count) -> OUT.printf("  %s: %d%n", reason, count));
    }

    static List<Path> javaFiles(Path path) throws IOException {
        if (!Files.isDirectory(path)) {
            return Compat.listOf(path);
        }
        try (Stream<Path> walk = Files.walk(path)) {
            return walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p)).collect(java.util.stream.Collectors.toList());
        }
    }
}
