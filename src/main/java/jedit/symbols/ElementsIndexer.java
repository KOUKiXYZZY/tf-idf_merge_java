package jedit.symbols;

import jedit.Compat;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;


/**
 * JDK と jar の宣言を、javac の宣言読み取り API（クラスファイルから読む）でシンボル表に入れる。
 * private なメンバーと、無名・ローカルのクラスは入れない。
 */
final class ElementsIndexer {
    private final SymbolDb db;
    private int skipped;

    private ElementsIndexer(SymbolDb db) {
        this.db = db;
    }

    static void indexJdk(SymbolDb db) {
        String key = "jdk";
        String fingerprint = System.getProperty("java.runtime.version") + " " + System.getProperty("java.home");
        if (db.upToDate(key, fingerprint)) {
            return;
        }
        ElementsIndexer indexer = new ElementsIndexer(db);
        db.begin();
        db.deleteOrigin("JDK");
        if (hasModules()) {
            indexModules(indexer);
        } else {
            indexRtJar(indexer);
        }
        db.markIndexed(key, "JDK", fingerprint);
        db.commit();
    }

    /** Java 9 以降か（jrt: のファイルシステムがあるか）。 */
    private static boolean hasModules() {
        try {
            FileSystems.getFileSystem(URI.create("jrt:/"));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Java 9 以降: モジュールごとにクラスを拾う。
     * モジュールの API（Elements.getModuleElement など）は Java 8 にないので、リフレクションで呼ぶ。
     */
    private static void indexModules(ElementsIndexer indexer) {
        Elements elements = elements(Compat.listOf("--add-modules", "ALL-SYSTEM"));
        java.lang.reflect.Method getModule;
        java.lang.reflect.Method getType;
        try {
            getModule = Elements.class.getMethod("getModuleElement", CharSequence.class);
            getType = Elements.class.getMethod("getTypeElement",
                    Class.forName("javax.lang.model.element.ModuleElement"), CharSequence.class);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));
        try (Stream<Path> modules = Files.list(jrt.getPath("/modules"))) {
            for (Path module : modules.collect(Collectors.toList())) {
                String moduleName = module.getFileName().toString();
                Object moduleElement = call(getModule, elements, moduleName);
                if (moduleElement == null) {
                    continue;
                }
                List<String> names;
                try (Stream<Path> walk = Files.walk(module)) {
                    names = walk.map(p -> module.relativize(p).toString())
                            .filter(ElementsIndexer::isTopLevelClassFile)
                            .map(ElementsIndexer::className)
                            .collect(Collectors.toList());
                }
                for (String name : names) {
                    indexer.addTopLevel(() -> (TypeElement) call(getType, elements, moduleElement, name), "JDK", moduleName);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Java 8: lib/rt.jar のクラスを拾う。 */
    private static void indexRtJar(ElementsIndexer indexer) {
        Path rt = java.nio.file.Paths.get(System.getProperty("java.home"), "lib", "rt.jar");
        if (!Files.isRegularFile(rt)) {
            throw new IllegalStateException("rt.jar not found: " + rt);
        }
        Elements elements = elements(Compat.<String>listOf());
        for (String name : classNames(rt)) {
            indexer.addTopLevel(() -> elements.getTypeElement(name), "JDK", "rt.jar");
        }
    }

    private static Object call(java.lang.reflect.Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** jar の中の、トップレベルのクラスの名前。 */
    private static List<String> classNames(Path jar) {
        List<String> names = new ArrayList<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!entry.isDirectory() && !name.startsWith("META-INF/") && isTopLevelClassFile(name)) {
                    names.add(className(name));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return names;
    }

    static void indexJars(SymbolDb db, List<Path> jars) {
        List<Path> changed = new ArrayList<>();
        for (Path jar : jars) {
            if (!db.upToDate(originPath(jar), fingerprint(jar))) {
                changed.add(jar);
            }
        }
        if (changed.isEmpty()) {
            return;
        }
        String classpath = jars.stream().map(p -> p.toAbsolutePath().toString())
                .collect(Collectors.joining(File.pathSeparator));
        Elements elements = elements(Compat.listOf("-cp", classpath));
        ElementsIndexer indexer = new ElementsIndexer(db);
        db.begin();
        for (Path jar : changed) {
            String origin = originPath(jar);
            db.deleteOriginPath(origin);
            List<String> names = classNames(jar);
            for (String name : names) {
                indexer.addTopLevel(() -> elements.getTypeElement(name), "JAR", origin);
            }
            db.markIndexed(origin, "JAR", fingerprint(jar));
        }
        db.commit();
    }

    private static String originPath(Path jar) {
        return jar.toAbsolutePath().normalize().toString();
    }

    private static String fingerprint(Path file) {
        try {
            return Files.size(file) + ":" + Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isTopLevelClassFile(String path) {
        return path.endsWith(".class") && !path.contains("$")
                && !path.endsWith("module-info.class") && !path.endsWith("package-info.class");
    }

    private static String className(String path) {
        return path.substring(0, path.length() - ".class".length()).replace('/', '.').replace('\\', '.');
    }

    /** javac を「空のソース 1 つ」で起動し、宣言を読むための Elements を得る。 */
    private static Elements elements(List<String> extraOptions) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("javac is not available (a JDK is required, not a JRE)");
        }
        JavaFileObject dummy = new SimpleJavaFileObject(URI.create("string:///Dummy.java"),
                JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return "class Dummy {}";
            }
        };
        List<String> options = new ArrayList<>(Compat.listOf("-proc:none"));
        options.addAll(extraOptions);
        JavaCompiler.CompilationTask task = compiler.getTask(null, null, diagnostic -> { }, options, null, Compat.listOf(dummy));
        // com.sun.source.util.JavacTask の analyze() と getElements() を呼ぶ。
        // JDK 8 ではこのクラスが tools.jar にあり、コンパイル時のクラスパスにないので、リフレクションで呼ぶ。
        try {
            Class<?> javacTask = Class.forName("com.sun.source.util.JavacTask", true, task.getClass().getClassLoader());
            call(javacTask.getMethod("analyze"), task);
            return (Elements) call(javacTask.getMethod("getElements"), task);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface Lookup {
        TypeElement find();
    }

    private void addTopLevel(Lookup lookup, String origin, String originPath) {
        try {
            TypeElement element = lookup.find();
            if (element != null && element.getNestingKind() == NestingKind.TOP_LEVEL) {
                addType(element, origin, originPath);
            }
        } catch (RuntimeException e) {
            skipped++; // 壊れたクラスファイルなどは飛ばす
        }
    }

    private void addType(TypeElement element, String origin, String originPath) {
        Set<Modifier> mods = element.getModifiers();
        if (mods.contains(Modifier.PRIVATE)) {
            return;
        }
        String fqn = element.getQualifiedName().toString();
        if (fqn.isEmpty()) {
            return;
        }
        String simpleName = element.getSimpleName().toString();
        Element enclosing = element.getEnclosingElement();
        String outer = enclosing instanceof TypeElement ? ((TypeElement) enclosing).getQualifiedName().toString() : null;
        String packageName = packageOf(element);
        // RECORD は Java 16 からの定数なので、名前で比べる（Java 8 でもコンパイルできるように）
        String kindName = element.getKind().name();
        String kind;
        switch (kindName) {
            case "INTERFACE":
            case "ENUM":
            case "RECORD":
                kind = kindName;
                break;
            case "ANNOTATION_TYPE":
                kind = "ANNOTATION";
                break;
            default:
                kind = "CLASS";
                break;
        }
        List<String> typeParams = new ArrayList<>();
        for (TypeParameterElement p : element.getTypeParameters()) {
            typeParams.add(TypePrinter.printTypeParameter(p));
        }
        long id = db.insertType(new TypeInfo(fqn, packageName, simpleName, outer, kind, typeParams, access(mods),
                mods.contains(Modifier.STATIC), mods.contains(Modifier.FINAL), mods.contains(Modifier.ABSTRACT),
                origin, originPath, 0));
        if (id < 0) {
            return; // 同じ名前の型が既に入っている
        }

        TypeMirror superclass = element.getSuperclass();
        if (superclass.getKind() != TypeKind.NONE) {
            db.insertRelation(id, new TypeRelation("EXTENDS", TypePrinter.print(superclass)));
        }
        String interfaceRelation = element.getKind() == ElementKind.INTERFACE ? "EXTENDS" : "IMPLEMENTS";
        for (TypeMirror parent : element.getInterfaces()) {
            db.insertRelation(id, new TypeRelation(interfaceRelation, TypePrinter.print(parent)));
        }

        for (Element member : element.getEnclosedElements()) {
            Set<Modifier> memberMods = member.getModifiers();
            if (memberMods.contains(Modifier.PRIVATE)) {
                continue;
            }
            switch (member.getKind().name()) {
                case "METHOD":
                case "CONSTRUCTOR": {
                    ExecutableElement executable = (ExecutableElement) member;
                    boolean constructor = member.getKind() == ElementKind.CONSTRUCTOR;
                    List<String> params = new ArrayList<>();
                    for (VariableElement p : executable.getParameters()) {
                        params.add(TypePrinter.print(p.asType()));
                    }
                    List<String> methodTypeParams = new ArrayList<>();
                    for (TypeParameterElement p : executable.getTypeParameters()) {
                        methodTypeParams.add(TypePrinter.printTypeParameter(p));
                    }
                    db.insertMethod(id, new MethodInfo(fqn, constructor ? "CONSTRUCTOR" : "METHOD",
                            constructor ? simpleName : member.getSimpleName().toString(), params,
                            constructor ? null : TypePrinter.print(executable.getReturnType()), methodTypeParams,
                            access(memberMods), memberMods.contains(Modifier.STATIC),
                            memberMods.contains(Modifier.ABSTRACT), executable.isVarArgs(), 0));
                    break;
                }
                case "FIELD":
                case "ENUM_CONSTANT":
                    db.insertField(id, new FieldInfo(fqn,
                            member.getKind() == ElementKind.ENUM_CONSTANT ? "ENUM_CONSTANT" : "FIELD",
                            member.getSimpleName().toString(), TypePrinter.print(member.asType()), access(memberMods),
                            memberMods.contains(Modifier.STATIC), memberMods.contains(Modifier.FINAL), 0));
                    break;
                case "CLASS":
                case "INTERFACE":
                case "ENUM":
                case "RECORD":
                case "ANNOTATION_TYPE":
                    try {
                        addType((TypeElement) member, origin, originPath);
                    } catch (RuntimeException e) {
                        skipped++;
                    }
                    break;
                default:
                    // 初期化ブロックなどは入れない
                    break;
            }
        }
    }

    private static String packageOf(Element element) {
        Element e = element;
        while (e != null && e.getKind() != ElementKind.PACKAGE) {
            e = e.getEnclosingElement();
        }
        return e instanceof javax.lang.model.element.PackageElement ? ((javax.lang.model.element.PackageElement) e).getQualifiedName().toString() : "";
    }

    static String access(Set<Modifier> mods) {
        if (mods.contains(Modifier.PUBLIC)) {
            return "public";
        }
        if (mods.contains(Modifier.PROTECTED)) {
            return "protected";
        }
        if (mods.contains(Modifier.PRIVATE)) {
            return "private";
        }
        return "package-private";
    }
}
