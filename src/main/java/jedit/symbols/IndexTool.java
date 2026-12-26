package jedit.symbols;

import jedit.Compat;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * シンボル表を作るコマンド。
 *
 * 引数: <シンボル表のファイル> [--jdk] [--jar <jar またはフォルダ>]... [--src <フォルダ>]...
 *       [--show <完全修飾名>]...
 */
public final class IndexTool {
    private static final PrintStream OUT = Compat.utf8(System.out);

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            OUT.println("usage: <symbols.db> [--jdk] [--jar <jar|dir>]... [--src <dir>]... [--show <fqn>]...");
            return;
        }
        boolean jdk = false;
        List<Path> jars = new ArrayList<>();
        List<Path> sources = new ArrayList<>();
        List<String> show = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--jdk":
                    jdk = true;
                    break;
                case "--jar":
                    i++;
                    jars.addAll(jarsIn(java.nio.file.Paths.get(args[i])));
                    break;
                case "--src":
                    i++;
                    sources.add(java.nio.file.Paths.get(args[i]));
                    break;
                case "--show":
                    i++;
                    show.add(args[i]);
                    break;
                default:
                    throw new IllegalArgumentException("unknown option: " + args[i]);
            }
        }
        try (SymbolDb db = SymbolDb.open(java.nio.file.Paths.get(args[0]))) {
            if (jdk) {
                long t = System.nanoTime();
                db.indexJdk();
                OUT.printf("JDK: %.1f 秒%n", (System.nanoTime() - t) / 1e9);
            }
            if (!jars.isEmpty()) {
                long t = System.nanoTime();
                db.indexJars(jars);
                OUT.printf("jar %d 個: %.1f 秒%n", jars.size(), (System.nanoTime() - t) / 1e9);
            }
            if (!sources.isEmpty()) {
                long t = System.nanoTime();
                db.indexSources(sources);
                OUT.printf("ソース %d か所: %.1f 秒%n", sources.size(), (System.nanoTime() - t) / 1e9);
            }
            db.stats().forEach((k, v) -> OUT.println(k + ": " + v));
            for (String fqn : show) {
                show(db, fqn);
            }
        }
    }

    private static List<Path> jarsIn(Path path) throws IOException {
        if (!Files.isDirectory(path)) {
            return Compat.listOf(path);
        }
        try (Stream<Path> walk = Files.walk(path)) {
            return walk.filter(p -> p.toString().endsWith(".jar")).collect(java.util.stream.Collectors.toList());
        }
    }

    private static void show(SymbolDb db, String spec) {
        // spec: 完全修飾名、または 完全修飾名#メンバー名
        int hash = spec.indexOf('#');
        String fqn = hash < 0 ? spec : spec.substring(0, hash);
        TypeInfo type = db.type(fqn);
        if (type == null) {
            OUT.println(fqn + ": (シンボル表にない)");
            return;
        }
        OUT.println(type.kind() + " " + type.fqn() + (type.typeParams().isEmpty() ? "" : "<" + String.join(", ", type.typeParams()) + ">")
                + "  [" + type.origin() + " " + type.originPath() + "]");
        for (TypeRelation r : db.relations(fqn)) {
            OUT.println("  " + r.relation() + " " + r.parentType());
        }
        if (hash < 0) {
            return;
        }
        String member = spec.substring(hash + 1);
        FieldInfo f = db.field(fqn, member);
        if (f != null) {
            OUT.println("  " + f.kind() + " " + f.type() + " " + f.name() + (f.isStatic() ? " static" : ""));
        }
        List<MethodInfo> methods = new ArrayList<>(db.methods(fqn, member));
        if (member.equals(type.simpleName())) {
            methods.addAll(db.constructors(fqn));
        }
        for (MethodInfo m : methods) {
            OUT.println("  " + m.kind() + " " + (m.typeParams().isEmpty() ? "" : "<" + String.join(", ", m.typeParams()) + "> ")
                    + (m.returnType() == null ? "" : m.returnType() + " ") + m.name()
                    + "(" + String.join(", ", m.paramTypes()) + ")" + (m.isStatic() ? " static" : "")
                    + (m.isVarargs() ? " varargs" : ""));
        }
    }
}
