package jedit.resolve;

import jedit.Compat;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

import org.antlr.v4.runtime.ParserRuleContext;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;

import jedit.CallEdit;
import jedit.JavaSource;
import jedit.parser.JavaParser;
import jedit.symbols.SymbolDb;
import jedit.symbols.TypePrinter;

/**
 * 解決器の答えを javac の答えと突き合わせるテスト用の道具。
 * 解決器が「解決できた」と答えた呼び出しについて、呼び出し先（宣言している型、名前、仮引数の型、
 * 戻り値の型）と式の型が javac と同じかを調べる。
 *
 * 引数: <シンボル表のファイル> [--cp <クラスパス>] [--show <件数>] <.java またはフォルダ>...
 */
public final class JavacCheck {
    private static final PrintStream OUT = Compat.utf8(System.out);

    /** javac が答えた呼び出し 1 つ。 */
    private static final class Answer {
        private final String owner;
        private final String name;
        private final List<String> params;
        private final String returnType;
        private final String exprType;

        Answer(String owner, String name, List<String> params, String returnType, String exprType) {
            this.owner = owner;
            this.name = name;
            this.params = params;
            this.returnType = returnType;
            this.exprType = exprType;
        }

        public String owner() {
            return owner;
        }

        public String name() {
            return name;
        }

        public List<String> params() {
            return params;
        }

        public String returnType() {
            return returnType;
        }

        public String exprType() {
            return exprType;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Answer)) {
                return false;
            }
            Answer other = (Answer) o;
            return java.util.Objects.equals(owner, other.owner)
                    && java.util.Objects.equals(name, other.name)
                    && java.util.Objects.equals(params, other.params)
                    && java.util.Objects.equals(returnType, other.returnType)
                    && java.util.Objects.equals(exprType, other.exprType);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(owner, name, params, returnType, exprType);
        }

        @Override
        public String toString() {
            return "Answer[owner=" + owner + ", name=" + name + ", params=" + params + ", returnType=" + returnType + ", exprType=" + exprType + "]";
        }
    }

    public static void main(String[] args) throws IOException {
        String classpath = "";
        int show = 30;
        List<Path> files = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--cp")) {
                classpath = args[++i];
            } else if (args[i].equals("--show")) {
                show = Integer.parseInt(args[++i]);
            } else {
                files.addAll(ResolveTool.javaFiles(java.nio.file.Paths.get(args[i])));
            }
        }

        Map<Path, String> texts = new HashMap<>();
        List<JavaFileObject> units = new ArrayList<>();
        for (Path file : files) {
            String text = Compat.readString(file, StandardCharsets.UTF_8);
            texts.put(file.toAbsolutePath().normalize(), text);
            units.add(new SimpleJavaFileObject(file.toAbsolutePath().normalize().toUri(),
                    JavaFileObject.Kind.SOURCE) {
                @Override
                public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                    return text;
                }
            });
        }

        // javac に解かせる
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        List<String> options = new ArrayList<>(Compat.listOf("-proc:none", "-Xlint:none", "-nowarn"));
        if (!classpath.isEmpty()) {
            options.addAll(Compat.listOf("-cp", expand(classpath)));
        }
        int[] errors = {0};
        JavacTask task = (JavacTask) compiler.getTask(null, null, d -> {
            if (d.getKind() == javax.tools.Diagnostic.Kind.ERROR) {
                errors[0]++;
            }
        }, options, null, units);
        Iterable<? extends CompilationUnitTree> trees = task.parse();
        task.analyze();
        Trees treeUtil = Trees.instance(task);
        SourcePositions positions = treeUtil.getSourcePositions();
        Map<Path, Map<String, Answer>> javacAnswers = new HashMap<>();
        for (CompilationUnitTree unit : trees) {
            Map<String, Answer> answers = new HashMap<>();
            javacAnswers.put(Path.of(unit.getSourceFile().toUri()).toAbsolutePath().normalize(), answers);
            new TreePathScanner<Void, Void>() {
                @Override
                public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
                    ExpressionTree select = node.getMethodSelect();
                    if (select instanceof MemberSelectTree || select instanceof IdentifierTree) {
                        put("M" + positions.getEndPosition(unit, select), node);
                    }
                    return super.visitMethodInvocation(node, unused);
                }

                @Override
                public Void visitNewClass(NewClassTree node, Void unused) {
                    if (node.getClassBody() == null) { // 無名クラスは javac では無名クラス自身のコンストラクタになる
                        put("N" + positions.getStartPosition(unit, node.getIdentifier()), node);
                    }
                    return super.visitNewClass(node, unused);
                }

                private void put(String key, com.sun.source.tree.Tree node) {
                    Element element = treeUtil.getElement(getCurrentPath());
                    if (element instanceof ExecutableElement
                            && ((ExecutableElement) element).getEnclosingElement() instanceof TypeElement) {
                        List<String> params = new ArrayList<>();
                        boolean broken = hasError(((ExecutableElement) element).getReturnType());
                        for (VariableElement p : ((ExecutableElement) element).getParameters()) {
                            params.add(TypePrinter.print(p.asType()));
                            broken |= hasError(p.asType());
                        }
                        TypeMirror type = treeUtil.getTypeMirror(getCurrentPath());
                        if (broken || type == null || hasError(type)) {
                            return; // javac 自身が型を解決できていない（jar が足りないなど）。比べられない
                        }
                        answers.put(key, new Answer(((TypeElement) ((ExecutableElement) element).getEnclosingElement()).getQualifiedName().toString(),
                                ((ExecutableElement) element).getSimpleName().toString(), params,
                                TypePrinter.print(((ExecutableElement) element).getReturnType()), type == null ? null : TypePrinter.print(type)));
                    }
                }
            }.scan(unit, null);
        }
        OUT.printf("javac: ファイル %d 個、エラー %d 件%n", files.size(), errors[0]);

        // 解決器に解かせて比べる
        int total = 0;
        int resolved = 0;
        int compared = 0;
        int targetMismatch = 0;
        int typeCompared = 0;
        int typeMismatch = 0;
        Map<String, Integer> reasons = new TreeMap<>();
        List<String> report = new ArrayList<>();
        try (SymbolDb db = SymbolDb.open(java.nio.file.Paths.get(args[0]))) {
            TypeResolver resolver = new TypeResolver(db);
            for (Path file : files) {
                Path key = file.toAbsolutePath().normalize();
                JavaSource source = JavaSource.parse(texts.get(key));
                Resolution r = resolver.resolve(source);
                Map<String, Answer> answers = javacAnswers.getOrDefault(key, Compat.mapOf());
                List<CallEdit> calls = new ArrayList<>(source.calls());
                calls.addAll(source.creations());
                for (CallEdit call : calls) {
                    ResolvedMethod target = r.target(call);
                    if (target == null) {
                        if (r.reason(call) != null) {
                            total++;
                            reasons.merge(r.reason(call), 1, Integer::sum);
                        }
                        continue;
                    }
                    total++;
                    resolved++;
                    Answer answer = answers.get(positionKey(call));
                    if (answer == null) {
                        continue; // javac が答えを持たない（無名クラスの生成、コンパイルエラーの箇所など）
                    }
                    compared++;
                    String where = file.getFileName() + ":" + call.line() + "  " + call.text();
                    boolean same = target.owner().equals(answer.owner()) && target.parameterTypes().equals(answer.params())
                            && (target.isConstructor() || (target.name().equals(answer.name())
                            && target.returnType().equals(answer.returnType())));
                    if (!same) {
                        targetMismatch++;
                        report.add("呼び出し先が違う: " + where + "\n    解決器: " + target + "\n    javac : " + answer.owner()
                                + "." + answer.name() + "(" + String.join(", ", answer.params()) + ") : "
                                + answer.returnType());
                        continue;
                    }
                    String type = r.typeOf(call);
                    if (type != null && !type.contains("?") && answer.exprType() != null && !target.isConstructor()) {
                        typeCompared++;
                        if (!type.equals(answer.exprType())) {
                            typeMismatch++;
                            report.add("式の型が違う: " + where + "\n    解決器: " + type + "\n    javac : "
                                    + answer.exprType());
                        }
                    }
                }
            }
        }
        OUT.printf("呼び出し %d か所のうち、解決 %d か所（%.1f%%）%n", total, resolved,
                total == 0 ? 0.0 : 100.0 * resolved / total);
        OUT.printf("javac と比べた呼び出し先 %d か所: 違い %d か所%n", compared, targetMismatch);
        OUT.printf("javac と比べた式の型 %d か所: 違い %d か所%n", typeCompared, typeMismatch);
        OUT.println("解決できなかった理由:");
        reasons.forEach((reason, count) -> OUT.printf("  %s: %d%n", reason, count));
        report.stream().limit(show).forEach(OUT::println);
        if (targetMismatch + typeMismatch > 0) {
            System.exit(1);
        }
    }

    /** javac が解決できなかった型（エラー型）を含むか。 */
    private static boolean hasError(TypeMirror type) {
        switch (type.getKind()) {
            case ERROR:
            case OTHER:
                return true;
            case DECLARED:
                for (TypeMirror arg : ((javax.lang.model.type.DeclaredType) type).getTypeArguments()) {
                    if (hasError(arg)) {
                        return true;
                    }
                }
                return false;
            case ARRAY:
                return hasError(((javax.lang.model.type.ArrayType) type).getComponentType());
            case WILDCARD: {
                javax.lang.model.type.WildcardType w = (javax.lang.model.type.WildcardType) type;
                return (w.getExtendsBound() != null && hasError(w.getExtendsBound()))
                        || (w.getSuperBound() != null && hasError(w.getSuperBound()));
            }
            default:
                return type.toString().equals("<any>");
        }
    }

    /** 呼び出しの位置。javac 側と同じ決め方: メソッド名の直後の文字位置、new では型名の先頭の文字位置。 */
    private static String positionKey(CallEdit call) {
        ParserRuleContext ctx = call.context();
        if (ctx instanceof JavaParser.MethodCallContext) {
            JavaParser.MethodCallContext m = (JavaParser.MethodCallContext) ctx;
            ParserRuleContext id = m.identifier();
            int end = id != null ? id.getStop().getStopIndex()
                    : (m.THIS() != null ? m.THIS() : m.SUPER()).getSymbol().getStopIndex();
            return "M" + (end + 1);
        }
        if (ctx instanceof JavaParser.SuperSuffixContext) {
            JavaParser.SuperSuffixContext s = (JavaParser.SuperSuffixContext) ctx;
            return "M" + (s.identifier().getStop().getStopIndex() + 1);
        }
        if (ctx instanceof JavaParser.ExplicitGenericInvocationSuffixContext) {
            JavaParser.ExplicitGenericInvocationSuffixContext s = (JavaParser.ExplicitGenericInvocationSuffixContext) ctx;
            return "M" + (s.identifier().getStop().getStopIndex() + 1);
        }
        if (ctx instanceof JavaParser.CreatorContext) {
            JavaParser.CreatorContext c = (JavaParser.CreatorContext) ctx;
            return "N" + c.createdName().getStart().getStartIndex();
        }
        return "N" + ((JavaParser.InnerCreatorContext) ctx).identifier().getStart().getStartIndex();
    }

    /** クラスパス中のフォルダは、その中の jar も加える（java コマンドが引数の * を展開してしまうため）。 */
    private static String expand(String classpath) throws IOException {
        List<String> parts = new ArrayList<>();
        for (String part : classpath.split(File.pathSeparator)) {
            parts.add(part);
            if (Files.isDirectory(java.nio.file.Paths.get(part))) {
                try (java.util.stream.Stream<Path> list = Files.walk(java.nio.file.Paths.get(part))) {
                    parts.addAll(list.filter(p -> p.toString().endsWith(".jar")).map(Path::toString)
                            .collect(Collectors.toList()));
                }
            }
        }
        return String.join(File.pathSeparator, parts);
    }
}
