package jedit.symbols;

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
import javax.lang.model.element.ModuleElement;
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

import com.sun.source.util.JavacTask;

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
        Elements elements = elements(List.of("--add-modules", "ALL-SYSTEM"));
        ElementsIndexer indexer = new ElementsIndexer(db);
        db.begin();
        db.deleteOrigin("JDK");
        FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));
        try (Stream<Path> modules = Files.list(jrt.getPath("/modules"))) {
            for (Path module : modules.toList()) {
                String moduleName = module.getFileName().toString();
                ModuleElement moduleElement = elements.getModuleElement(moduleName);
                if (moduleElement == null) {
                    continue;
                }
                List<String> names;
                try (Stream<Path> walk = Files.walk(module)) {
                    names = walk.map(p -> module.relativize(p).toString())
                            .filter(ElementsIndexer::isTopLevelClassFile)
                            .map(ElementsIndexer::className)
                            .toList();
                }
                for (String name : names) {
                    indexer.addTopLevel(() -> elements.getTypeElement(moduleElement, name), "JDK", moduleName);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        db.markIndexed(key, "JDK", fingerprint);
        db.commit();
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
        Elements elements = elements(List.of("-cp", classpath));
        ElementsIndexer indexer = new ElementsIndexer(db);
        db.begin();
        for (Path jar : changed) {
            String origin = originPath(jar);
            db.deleteOriginPath(origin);
            List<String> names = new ArrayList<>();
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                var entries = zip.entries();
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
        List<String> options = new ArrayList<>(List.of("-proc:none"));
        options.addAll(extraOptions);
        JavacTask task = (JavacTask) compiler.getTask(null, null, diagnostic -> { }, options, null, List.of(dummy));
        try {
            task.analyze();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return task.getElements();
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
        String outer = enclosing instanceof TypeElement outerType ? outerType.getQualifiedName().toString() : null;
        String packageName = packageOf(element);
        String kind = switch (element.getKind()) {
            case INTERFACE -> "INTERFACE";
            case ENUM -> "ENUM";
            case RECORD -> "RECORD";
            case ANNOTATION_TYPE -> "ANNOTATION";
            default -> "CLASS";
        };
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
            switch (member.getKind()) {
                case METHOD, CONSTRUCTOR -> {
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
                }
                case FIELD, ENUM_CONSTANT -> db.insertField(id, new FieldInfo(fqn,
                        member.getKind() == ElementKind.ENUM_CONSTANT ? "ENUM_CONSTANT" : "FIELD",
                        member.getSimpleName().toString(), TypePrinter.print(member.asType()), access(memberMods),
                        memberMods.contains(Modifier.STATIC), memberMods.contains(Modifier.FINAL), 0));
                case CLASS, INTERFACE, ENUM, RECORD, ANNOTATION_TYPE -> {
                    try {
                        addType((TypeElement) member, origin, originPath);
                    } catch (RuntimeException e) {
                        skipped++;
                    }
                }
                default -> {
                    // 初期化ブロックなどは入れない
                }
            }
        }
    }

    private static String packageOf(Element element) {
        Element e = element;
        while (e != null && e.getKind() != ElementKind.PACKAGE) {
            e = e.getEnclosingElement();
        }
        return e instanceof javax.lang.model.element.PackageElement p ? p.getQualifiedName().toString() : "";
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
