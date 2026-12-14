package jedit.demo;

import jedit.Compat;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.JavaSyntaxException;
import jedit.MethodEdit;

/**
 * 実際の Java ファイルで、解析・往復・書き換えをまとめて試す。ファイルは読むだけで、書き戻さない。
 *
 * 引数: フォルダ、.java ファイル、.zip / .jar のいずれか（複数可）。
 *       --limit=N で、試すファイル数の上限（既定は無制限）。
 */
public final class TryFiles {
    private static final PrintStream OUT = Compat.utf8(System.out);

    private int files;
    private int nonUtf8;
    private int parseFailed;
    private int roundTripFailed;
    private long methods;
    private long calls;
    private final Map<String, Integer> editFailed = new LinkedHashMap<>();
    private final List<String> problems = new ArrayList<>();
    private int limit = Integer.MAX_VALUE;

    public static void main(String[] args) throws IOException {
        TryFiles t = new TryFiles();
        long start = System.nanoTime();
        List<String> inputs = new ArrayList<>();
        for (String a : args) {
            if (a.startsWith("--limit=")) {
                t.limit = Integer.parseInt(a.substring("--limit=".length()));
            } else {
                inputs.add(a);
            }
        }
        for (String input : inputs) {
            t.run(java.nio.file.Paths.get(input));
        }
        t.report((System.nanoTime() - start) / 1_000_000_000.0);
    }

    private void run(Path input) throws IOException {
        String lower = input.toString().toLowerCase();
        if (lower.endsWith(".zip") || lower.endsWith(".jar")) {
            try (ZipFile zip = new ZipFile(input.toFile())) {
                java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements() && files < limit) {
                    ZipEntry e = entries.nextElement();
                    if (!e.isDirectory() && e.getName().endsWith(".java")) {
                        check(input.getFileName() + "!" + e.getName(), Compat.readAllBytes(zip.getInputStream(e)));
                    }
                }
            }
        } else if (Files.isDirectory(input)) {
            List<Path> list;
            try (Stream<Path> walk = Files.walk(input)) {
                list = walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p)).collect(java.util.stream.Collectors.toList());
            }
            for (Path p : list) {
                if (files >= limit) {
                    break;
                }
                check(p.toString(), Files.readAllBytes(p));
            }
        } else {
            check(input.toString(), Files.readAllBytes(input));
        }
    }

    private void check(String name, byte[] bytes) {
        files++;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            nonUtf8++;
            text = new String(bytes, Charset.forName("windows-31j"));
        }

        JavaSource plain;
        try {
            plain = JavaSource.parse(text);
        } catch (JavaSyntaxException e) {
            parseFailed++;
            problem("解析できない", name, e.getMessage());
            return;
        } catch (RuntimeException | StackOverflowError e) {
            parseFailed++;
            problem("解析中に例外", name, String.valueOf(e));
            return;
        }
        if (!plain.text().equals(text)) {
            roundTripFailed++;
            problem("往復で差が出た", name, "");
            return;
        }
        methods += plain.methods().size();
        calls += plain.calls().size();

        edit("追加（仮引数・実引数・先頭と末尾の文）", name, text, s -> {
            for (MethodEdit m : all(s)) {
                m.addParameter(0, "int zzFirst").addParameter("int zzLast");
                if (m.hasBody()) {
                    m.insertAtStart("int zzStart = 0;").insertAtEnd("int zzEnd = 0;");
                }
            }
            for (CallEdit c : s.calls()) {
                c.addArgument(0, "0").addArgument("1");
            }
        });
        edit("削除（先頭の引数）", name, text, s -> {
            for (MethodEdit m : all(s)) {
                if (m.parameterCount() > 0) {
                    m.removeParameter(0);
                }
            }
            for (CallEdit c : s.calls()) {
                if (c.argumentCount() > 0) {
                    c.removeArgument(0);
                }
            }
        });
        edit("削除（全引数）と追加", name, text, s -> {
            for (MethodEdit m : all(s)) {
                for (int i = 0; i < m.parameterCount(); i++) {
                    m.removeParameter(i);
                }
                m.addParameter(0, "int zz");
            }
            for (CallEdit c : s.calls()) {
                for (int i = 0; i < c.argumentCount(); i++) {
                    c.removeArgument(i);
                }
                c.addArgument(0, "0");
            }
        });
        edit("改名", name, text, s -> {
            for (MethodEdit m : s.methods()) {
                m.rename(m.name() + "Zz");
            }
            for (CallEdit c : s.calls()) {
                if (!c.name().equals("this") && !c.name().equals("super")) {
                    c.rename(c.name() + "Zz");
                }
            }
        });
        edit("メソッドの削除", name, text, s -> s.methods().forEach(MethodEdit::remove));
    }

    /** メソッドとコンストラクタの両方。 */
    private static List<MethodEdit> all(JavaSource s) {
        List<MethodEdit> list = new ArrayList<>(s.methods());
        list.addAll(s.constructors());
        return list;
    }

    private void edit(String kind, String name, String text, Consumer<JavaSource> edits) {
        try {
            JavaSource s = JavaSource.parse(text);
            edits.accept(s);
            s.text(); // 結果が構文エラーなら RewriteException
        } catch (RuntimeException e) {
            editFailed.merge(kind, 1, Integer::sum);
            problem("書き換え失敗: " + kind, name, String.valueOf(e.getMessage()));
        }
    }

    private void problem(String kind, String name, String detail) {
        if (problems.size() < 40) {
            problems.add(kind + " | " + name + " | " + detail);
        }
    }

    private void report(double seconds) {
        OUT.println("ファイル数          : " + files);
        OUT.println("UTF-8 以外          : " + nonUtf8);
        OUT.println("解析できない        : " + parseFailed);
        OUT.println("往復で差が出た      : " + roundTripFailed);
        OUT.println("メソッド宣言の数    : " + methods);
        OUT.println("メソッド呼び出しの数: " + calls);
        if (editFailed.isEmpty()) {
            OUT.println("書き換え失敗        : 0");
        } else {
            editFailed.forEach((k, v) -> OUT.println("書き換え失敗 [" + k + "]: " + v));
        }
        OUT.printf("所要時間            : %.1f 秒%n", seconds);
        if (!problems.isEmpty()) {
            OUT.println("--- 問題（先頭 " + problems.size() + " 件）---");
            problems.forEach(OUT::println);
        }
    }
}
