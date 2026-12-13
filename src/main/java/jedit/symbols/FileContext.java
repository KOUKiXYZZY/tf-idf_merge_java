package jedit.symbols;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jedit.parser.JavaParser;

/** ソース 1 ファイルの package 文と import 文。型名を完全修飾名に直すときに使う。 */
public final class FileContext {
    private final String packageName;
    private final Map<String, String> singleImports = new LinkedHashMap<>();        // 単純名 → 完全修飾名
    private final List<String> onDemandImports = new ArrayList<>();                 // パッケージまたは型
    private final Map<String, List<String>> staticSingleImports = new LinkedHashMap<>(); // メンバー名 → 型
    private final List<String> staticOnDemandImports = new ArrayList<>();           // 型

    private FileContext(String packageName) {
        this.packageName = packageName;
    }

    public static FileContext of(JavaParser.CompilationunitContext tree) {
        String pkg = tree.packageDeclaration() == null ? "" : tree.packageDeclaration().qualifiedName().getText();
        FileContext context = new FileContext(pkg);
        for (JavaParser.ImportDeclarationContext imp : tree.importDeclaration()) {
            String name = imp.qualifiedName().getText();
            boolean onDemand = imp.MUL() != null;
            if (imp.STATIC() != null) {
                if (onDemand) {
                    context.staticOnDemandImports.add(name);
                } else {
                    int dot = name.lastIndexOf('.');
                    if (dot > 0) {
                        context.staticSingleImports
                                .computeIfAbsent(name.substring(dot + 1), k -> new ArrayList<>())
                                .add(name.substring(0, dot));
                    }
                }
            } else if (onDemand) {
                context.onDemandImports.add(name);
            } else {
                context.singleImports.put(name.substring(name.lastIndexOf('.') + 1), name);
            }
        }
        return context;
    }

    public String packageName() {
        return packageName;
    }

    public Map<String, String> singleImports() {
        return singleImports;
    }

    public List<String> onDemandImports() {
        return onDemandImports;
    }

    /** import static a.B.name; の name → [a.B]。 */
    public Map<String, List<String>> staticSingleImports() {
        return staticSingleImports;
    }

    /** import static a.B.*; の a.B。 */
    public List<String> staticOnDemandImports() {
        return staticOnDemandImports;
    }
}
