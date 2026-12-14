package jedit.symbols;

import jedit.Compat;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;
import jedit.symbols.SourceShapes.Parameter;
import jedit.symbols.SourceShapes.TypeParameter;

/**
 * プロジェクトのソース（.java）の宣言を、ANTLR のパース木からシンボル表に入れる。
 *
 * 2 段階で行う: まず全ファイルの型名を登録し、次に継承関係とメンバーを登録する
 * （シグネチャ中の型名を完全修飾名に直すには、全ファイルの型名が先に要るため）。
 * メソッドの中で宣言されたローカルクラスと無名クラスは入れない。
 */
final class SourceIndexer {
    private SourceIndexer() {
    }

    /** ファイル 1 つぶんの、まだ名前を直していない宣言。 */
    private static final class RawFile {
        String path;
        String fingerprint;
        FileContext context;
        final List<Decl> types = new ArrayList<>();
    }

    private static final class Decl {
        String fqn;
        String outerFqn;
        String simpleName;
        String kind;
        Set<String> mods;
        boolean nestedInInterface;
        int line;
        List<TypeParameter> typeParams = new ArrayList<>();
        final List<RawType> extendsTypes = new ArrayList<>();
        final List<RawType> implementsTypes = new ArrayList<>();
        final List<Method> methods = new ArrayList<>();
        final List<Field> fields = new ArrayList<>();
        final List<Parameter> recordComponents = new ArrayList<>();
        boolean compactConstructor;
        final List<Decl> nested = new ArrayList<>();
        final List<String> enclosing = new ArrayList<>(); // 自分を先頭に、外側へ
        final Set<String> typeVars = new LinkedHashSet<>();
        long id = -1;
    }

    private static final class Method {
        private final boolean constructor;
        private final String name;
        private final List<Parameter> params;
        private final RawType returnType;
        private final List<TypeParameter> typeParams;
        private final Set<String> mods;
        private final boolean hasBody;
        private final int line;

        Method(boolean constructor, String name, List<Parameter> params, RawType returnType,
                List<TypeParameter> typeParams, Set<String> mods, boolean hasBody, int line) {
            this.constructor = constructor;
            this.name = name;
            this.params = params;
            this.returnType = returnType;
            this.typeParams = typeParams;
            this.mods = mods;
            this.hasBody = hasBody;
            this.line = line;
        }

        public boolean constructor() {
            return constructor;
        }

        public String name() {
            return name;
        }

        public List<Parameter> params() {
            return params;
        }

        public RawType returnType() {
            return returnType;
        }

        public List<TypeParameter> typeParams() {
            return typeParams;
        }

        public Set<String> mods() {
            return mods;
        }

        public boolean hasBody() {
            return hasBody;
        }

        public int line() {
            return line;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Method)) {
                return false;
            }
            Method other = (Method) o;
            return constructor == other.constructor
                    && java.util.Objects.equals(name, other.name)
                    && java.util.Objects.equals(params, other.params)
                    && java.util.Objects.equals(returnType, other.returnType)
                    && java.util.Objects.equals(typeParams, other.typeParams)
                    && java.util.Objects.equals(mods, other.mods)
                    && hasBody == other.hasBody
                    && line == other.line;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(constructor, name, params, returnType, typeParams, mods, hasBody, line);
        }

        @Override
        public String toString() {
            return "Method[constructor=" + constructor + ", name=" + name + ", params=" + params + ", returnType=" + returnType + ", typeParams=" + typeParams + ", mods=" + mods + ", hasBody=" + hasBody + ", line=" + line + "]";
        }
    }

    private static final class Field {
        private final String kind;
        private final String name;
        private final RawType type;
        private final Set<String> mods;
        private final int line;

        Field(String kind, String name, RawType type, Set<String> mods, int line) {
            this.kind = kind;
            this.name = name;
            this.type = type;
            this.mods = mods;
            this.line = line;
        }

        public String kind() {
            return kind;
        }

        public String name() {
            return name;
        }

        public RawType type() {
            return type;
        }

        public Set<String> mods() {
            return mods;
        }

        public int line() {
            return line;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Field)) {
                return false;
            }
            Field other = (Field) o;
            return java.util.Objects.equals(kind, other.kind)
                    && java.util.Objects.equals(name, other.name)
                    && java.util.Objects.equals(type, other.type)
                    && java.util.Objects.equals(mods, other.mods)
                    && line == other.line;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(kind, name, type, mods, line);
        }

        @Override
        public String toString() {
            return "Field[kind=" + kind + ", name=" + name + ", type=" + type + ", mods=" + mods + ", line=" + line + "]";
        }
    }

    /** フォルダはその下の .java すべてに広げて読む。 */
    static void indexPaths(SymbolDb db, List<Path> paths) {
        List<Path> files = new ArrayList<>();
        for (Path path : paths) {
            if (!Files.isDirectory(path)) {
                files.add(path);
                continue;
            }
            try (Stream<Path> walk = Files.walk(path)) {
                walk.filter(p -> p.toString().endsWith(".java") && Files.isRegularFile(p)).forEach(files::add);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        indexFiles(db, files);
    }

    static void indexFiles(SymbolDb db, List<Path> files) {
        // 1 つでも変わっていたら、渡されたファイルをすべて読み直す
        // （ほかのファイルのシグネチャに書かれた型名の解決が、変わったファイルに左右されるため）
        boolean changed = false;
        for (Path file : files) {
            changed |= !db.upToDate(file.toAbsolutePath().normalize().toString(), fingerprint(file));
        }
        if (!changed) {
            return;
        }
        List<RawFile> raws = new ArrayList<>();
        for (Path file : files) {
            String path = file.toAbsolutePath().normalize().toString();
            String fingerprint = fingerprint(file);
            RawFile raw = new RawFile();
            raw.path = path;
            raw.fingerprint = fingerprint;
            try {
                JavaParser.CompilationunitContext tree = JavaSource.parse(read(file)).tree();
                raw.context = FileContext.of(tree);
                extract(tree, raw);
            } catch (RuntimeException e) {
                // 構文エラーなどで読めないファイルは、型なしとして記録する（次回も読み直さない）
                raw.context = null;
            }
            raws.add(raw);
        }
        db.begin();
        for (RawFile raw : raws) {
            db.deleteOriginPath(raw.path);
        }
        for (RawFile raw : raws) {
            for (Decl d : raw.types) {
                insertTypes(db, d, raw);
            }
        }
        db.flush();
        // 継承関係を先に全部入れる（親から受け継ぐ入れ子型の名前を、メンバーの型で使えるように）
        for (RawFile raw : raws) {
            if (raw.context != null) {
                TypeNames names = new TypeNames(db, raw.context);
                for (Decl d : raw.types) {
                    insertRelations(db, d, names);
                }
            }
        }
        db.flush();
        for (RawFile raw : raws) {
            if (raw.context != null) {
                TypeNames names = new TypeNames(db, raw.context);
                for (Decl d : raw.types) {
                    insertMembers(db, d, names);
                }
            }
        }
        for (RawFile raw : raws) {
            db.markIndexed(raw.path, "SOURCE", raw.fingerprint);
        }
        db.commit();
    }

    /** UTF-8 で読み、UTF-8 でなければ Shift_JIS（windows-31j）として読む。 */
    static String read(Path file) {
        try {
            byte[] bytes = Files.readAllBytes(file);
            try {
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            } catch (CharacterCodingException e) {
                return new String(bytes, Charset.forName("windows-31j"));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String fingerprint(Path file) {
        try {
            return Files.size(file) + ":" + Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---------------------------------------------------------------- パース木からの取り出し

    private static void extract(JavaParser.CompilationunitContext tree, RawFile raw) {
        for (JavaParser.TypeDeclarationContext td : tree.typeDeclaration()) {
            Set<String> mods = SourceShapes.modifiers(td.classOrInterfaceModifier());
            Decl d = type(firstDeclaration(td), mods, null, raw.context.packageName());
            if (d != null) {
                raw.types.add(d);
            }
        }
    }

    private static ParserRuleContext firstDeclaration(ParserRuleContext parent) {
        for (org.antlr.v4.runtime.tree.ParseTree child : parent.children) {
            if (child instanceof JavaParser.ClassDeclarationContext
                    || child instanceof JavaParser.InterfaceDeclarationContext
                    || child instanceof JavaParser.EnumDeclarationContext
                    || child instanceof JavaParser.RecordDeclarationContext
                    || child instanceof JavaParser.AnnotationTypeDeclarationContext) {
                return (ParserRuleContext) child;
            }
        }
        return null;
    }

    private static Decl type(ParserRuleContext ctx, Set<String> mods, Decl outer, String packageName) {
        if (ctx == null) {
            return null;
        }
        Decl d = new Decl();
        d.mods = mods;
        d.line = ctx.getStart().getLine();
        d.nestedInInterface = outer != null
                && (outer.kind.equals("INTERFACE") || outer.kind.equals("ANNOTATION"));

        JavaParser.IdentifierContext nameNode;
        if (ctx instanceof JavaParser.ClassDeclarationContext) {
            JavaParser.ClassDeclarationContext c = (JavaParser.ClassDeclarationContext) ctx;
            d.kind = "CLASS";
            nameNode = c.identifier();
            d.typeParams = SourceShapes.typeParameters(c.typeParameters());
        } else if (ctx instanceof JavaParser.InterfaceDeclarationContext) {
            JavaParser.InterfaceDeclarationContext c = (JavaParser.InterfaceDeclarationContext) ctx;
            d.kind = "INTERFACE";
            nameNode = c.identifier();
            d.typeParams = SourceShapes.typeParameters(c.typeParameters());
        } else if (ctx instanceof JavaParser.EnumDeclarationContext) {
            JavaParser.EnumDeclarationContext c = (JavaParser.EnumDeclarationContext) ctx;
            d.kind = "ENUM";
            nameNode = c.identifier();
        } else if (ctx instanceof JavaParser.RecordDeclarationContext) {
            JavaParser.RecordDeclarationContext c = (JavaParser.RecordDeclarationContext) ctx;
            d.kind = "RECORD";
            nameNode = c.identifier();
            d.typeParams = SourceShapes.typeParameters(c.typeParameters());
        } else {
            d.kind = "ANNOTATION";
            nameNode = ((JavaParser.AnnotationTypeDeclarationContext) ctx).identifier();
        }
        d.simpleName = nameNode.getText();
        if (outer != null) {
            d.outerFqn = outer.fqn;
            d.fqn = outer.fqn + "." + d.simpleName;
            d.enclosing.add(d.fqn);
            d.enclosing.addAll(outer.enclosing);
            d.typeVars.addAll(outer.typeVars);
        } else {
            d.fqn = packageName.isEmpty() ? d.simpleName : packageName + "." + d.simpleName;
            d.enclosing.add(d.fqn);
        }
        for (TypeParameter p : d.typeParams) {
            d.typeVars.add(p.name());
        }

        if (ctx instanceof JavaParser.ClassDeclarationContext) {
            JavaParser.ClassDeclarationContext c = (JavaParser.ClassDeclarationContext) ctx;
            if (c.EXTENDS() != null) {
                d.extendsTypes.add(RawType.of(c.typeType()));
            }
            addAll(d.implementsTypes, SourceShapes.typeListAfter(c, JavaParser.IMPLEMENTS));
            for (JavaParser.ClassBodyDeclarationContext m : c.classBody().classBodyDeclaration()) {
                classMember(d, m, packageName);
            }
        } else if (ctx instanceof JavaParser.InterfaceDeclarationContext) {
            JavaParser.InterfaceDeclarationContext c = (JavaParser.InterfaceDeclarationContext) ctx;
            addAll(d.extendsTypes, SourceShapes.typeListAfter(c, JavaParser.EXTENDS));
            for (JavaParser.InterfaceBodyDeclarationContext m : c.interfaceBody().interfaceBodyDeclaration()) {
                interfaceMember(d, m, packageName);
            }
        } else if (ctx instanceof JavaParser.EnumDeclarationContext) {
            JavaParser.EnumDeclarationContext c = (JavaParser.EnumDeclarationContext) ctx;
            addAll(d.implementsTypes, SourceShapes.typeListAfter(c, JavaParser.IMPLEMENTS));
            if (c.enumConstants() != null) {
                for (JavaParser.EnumConstantContext constant : c.enumConstants().enumConstant()) {
                    d.fields.add(new Field("ENUM_CONSTANT", constant.identifier().getText(), RawType.named(d.fqn),
                            Compat.setOf("public", "static", "final"), constant.getStart().getLine()));
                }
            }
            if (c.enumBodyDeclarations() != null) {
                for (JavaParser.ClassBodyDeclarationContext m : c.enumBodyDeclarations().classBodyDeclaration()) {
                    classMember(d, m, packageName);
                }
            }
        } else if (ctx instanceof JavaParser.RecordDeclarationContext) {
            JavaParser.RecordDeclarationContext c = (JavaParser.RecordDeclarationContext) ctx;
            addAll(d.implementsTypes, SourceShapes.typeListAfter(c, JavaParser.IMPLEMENTS));
            if (c.recordHeader().recordComponentList() != null) {
                for (JavaParser.RecordComponentContext rc : c.recordHeader().recordComponentList().recordComponent()) {
                    boolean varargs = rc.ELLIPSIS() != null;
                    d.recordComponents.add(new Parameter(rc.identifier().getText(),
                            RawType.of(rc.typeType()).withExtraDims(varargs ? 1 : 0), varargs));
                }
            }
            for (org.antlr.v4.runtime.tree.ParseTree child : c.recordBody().children) {
                if (child instanceof JavaParser.ClassBodyDeclarationContext) {
                    JavaParser.ClassBodyDeclarationContext m = (JavaParser.ClassBodyDeclarationContext) child;
                    classMember(d, m, packageName);
                } else if (child instanceof JavaParser.CompactConstructorDeclarationContext) {
                    d.compactConstructor = true;
                }
            }
        } else {
            JavaParser.AnnotationTypeDeclarationContext c = (JavaParser.AnnotationTypeDeclarationContext) ctx;
            for (JavaParser.AnnotationTypeElementDeclarationContext m
                    : c.annotationTypeBody().annotationTypeElementDeclaration()) {
                annotationMember(d, m, packageName);
            }
        }
        return d;
    }

    private static void addAll(List<RawType> target, JavaParser.TypeListContext list) {
        if (list != null) {
            for (JavaParser.TypeTypeContext t : list.typeType()) {
                target.add(RawType.of(t));
            }
        }
    }

    private static void classMember(Decl d, JavaParser.ClassBodyDeclarationContext m, String packageName) {
        JavaParser.MemberDeclarationContext member = m.memberDeclaration();
        if (member == null) {
            return; // 初期化ブロックや空の宣言
        }
        Set<String> mods = SourceShapes.modifiers(m.modifier());
        if (member.methodDeclaration() != null) {
            d.methods.add(method(member.methodDeclaration(), mods, null));
        } else if (member.genericMethodDeclaration() != null) {
            d.methods.add(method(member.genericMethodDeclaration().methodDeclaration(), mods,
                    member.genericMethodDeclaration().typeParameters()));
        } else if (member.constructorDeclaration() != null) {
            d.methods.add(constructor(member.constructorDeclaration(), mods, null));
        } else if (member.genericConstructorDeclaration() != null) {
            d.methods.add(constructor(member.genericConstructorDeclaration().constructorDeclaration(), mods,
                    member.genericConstructorDeclaration().typeParameters()));
        } else if (member.fieldDeclaration() != null) {
            JavaParser.FieldDeclarationContext f = member.fieldDeclaration();
            RawType type = RawType.of(f.typeType());
            for (JavaParser.VariableDeclaratorContext v : f.variableDeclarators().variableDeclarator()) {
                JavaParser.VariableDeclaratorIdContext id = v.variableDeclaratorId();
                d.fields.add(new Field("FIELD", id.identifier().getText(),
                        type.withExtraDims(RawType.countBrackets(id)), mods, v.getStart().getLine()));
            }
        } else {
            Decl nested = type(firstDeclaration(member), mods, d, packageName);
            if (nested != null) {
                d.nested.add(nested);
            }
        }
    }

    private static void interfaceMember(Decl d, JavaParser.InterfaceBodyDeclarationContext m, String packageName) {
        JavaParser.InterfaceMemberDeclarationContext member = m.interfaceMemberDeclaration();
        if (member == null) {
            return;
        }
        Set<String> mods = SourceShapes.modifiers(m.modifier());
        if (member.constDeclaration() != null) {
            JavaParser.ConstDeclarationContext c = member.constDeclaration();
            RawType type = RawType.of(c.typeType());
            for (JavaParser.ConstantDeclaratorContext v : c.constantDeclarator()) {
                d.fields.add(new Field("FIELD", v.identifier().getText(),
                        type.withExtraDims(RawType.countBrackets(v)), mods, v.getStart().getLine()));
            }
        } else if (member.interfaceMethodDeclaration() != null) {
            JavaParser.InterfaceMethodDeclarationContext im = member.interfaceMethodDeclaration();
            Set<String> all = new LinkedHashSet<>(mods);
            all.addAll(SourceShapes.modifiers(im.interfaceMethodModifier()));
            d.methods.add(interfaceMethod(im.interfaceCommonBodyDeclaration(), all, null));
        } else if (member.genericInterfaceMethodDeclaration() != null) {
            JavaParser.GenericInterfaceMethodDeclarationContext im = member.genericInterfaceMethodDeclaration();
            Set<String> all = new LinkedHashSet<>(mods);
            all.addAll(SourceShapes.modifiers(im.interfaceMethodModifier()));
            d.methods.add(interfaceMethod(im.interfaceCommonBodyDeclaration(), all, im.typeParameters()));
        } else {
            Decl nested = type(firstDeclaration(member), mods, d, packageName);
            if (nested != null) {
                d.nested.add(nested);
            }
        }
    }

    private static void annotationMember(Decl d, JavaParser.AnnotationTypeElementDeclarationContext m,
                                         String packageName) {
        JavaParser.AnnotationTypeElementRestContext rest = m.annotationTypeElementRest();
        if (rest == null) {
            return;
        }
        Set<String> mods = SourceShapes.modifiers(m.modifier());
        if (rest.typeType() != null) {
            RawType type = RawType.of(rest.typeType());
            JavaParser.AnnotationMethodOrConstantRestContext r = rest.annotationMethodOrConstantRest();
            if (r.annotationMethodRest() != null) {
                d.methods.add(new Method(false, r.annotationMethodRest().identifier().getText(), Compat.listOf(), type,
                        Compat.listOf(), mods, false, rest.getStart().getLine()));
            } else {
                for (JavaParser.VariableDeclaratorContext v
                        : r.annotationConstantRest().variableDeclarators().variableDeclarator()) {
                    d.fields.add(new Field("FIELD", v.variableDeclaratorId().identifier().getText(), type, mods,
                            v.getStart().getLine()));
                }
            }
        } else {
            Decl nested = type(firstDeclaration(rest), mods, d, packageName);
            if (nested != null) {
                d.nested.add(nested);
            }
        }
    }

    private static Method method(JavaParser.MethodDeclarationContext m, Set<String> mods,
                                 JavaParser.TypeParametersContext typeParams) {
        RawType returnType = RawType.of(m.typeTypeOrVoid()).withExtraDims(RawType.countBrackets(m));
        return new Method(false, m.identifier().getText(), SourceShapes.parameters(m.formalParameters()),
                returnType, SourceShapes.typeParameters(typeParams), mods, m.methodBody().block() != null,
                m.getStart().getLine());
    }

    private static Method interfaceMethod(JavaParser.InterfaceCommonBodyDeclarationContext m, Set<String> mods,
                                          JavaParser.TypeParametersContext typeParams) {
        RawType returnType = RawType.of(m.typeTypeOrVoid()).withExtraDims(RawType.countBrackets(m));
        return new Method(false, m.identifier().getText(), SourceShapes.parameters(m.formalParameters()),
                returnType, SourceShapes.typeParameters(typeParams), mods, m.methodBody().block() != null,
                m.getStart().getLine());
    }

    private static Method constructor(JavaParser.ConstructorDeclarationContext c, Set<String> mods,
                                      JavaParser.TypeParametersContext typeParams) {
        return new Method(true, c.identifier().getText(), SourceShapes.parameters(c.formalParameters()), null,
                SourceShapes.typeParameters(typeParams), mods, true, c.getStart().getLine());
    }

    // ---------------------------------------------------------------- シンボル表への書き込み

    private static boolean isInterfaceLike(Decl d) {
        return d.kind.equals("INTERFACE") || d.kind.equals("ANNOTATION");
    }

    private static void insertTypes(SymbolDb db, Decl d, RawFile raw) {
        boolean implicitlyStatic = d.outerFqn != null
                && (d.nestedInInterface || !d.kind.equals("CLASS"));
        String access = d.nestedInInterface ? "public" : SourceShapes.access(d.mods);
        int dot = d.enclosing.get(d.enclosing.size() - 1).lastIndexOf('.');
        String packageName = dot < 0 ? "" : d.enclosing.get(d.enclosing.size() - 1).substring(0, dot);
        List<String> paramNames = d.typeParams.stream().map(TypeParameter::name).collect(java.util.stream.Collectors.toList());
        d.id = db.insertType(new TypeInfo(d.fqn, packageName, d.simpleName, d.outerFqn, d.kind, paramNames, access,
                d.mods.contains("static") || implicitlyStatic,
                d.mods.contains("final") || d.kind.equals("RECORD") || d.kind.equals("ENUM"),
                d.mods.contains("abstract") || isInterfaceLike(d), "SOURCE", raw.path, d.line));
        for (Decl nested : d.nested) {
            insertTypes(db, nested, raw);
        }
    }

    private static void insertMembers(SymbolDb db, Decl d, TypeNames names) {
        if (d.id >= 0) {
            writeMembers(db, d, names);
        }
        for (Decl nested : d.nested) {
            insertMembers(db, nested, names);
        }
    }

    private static List<String> printTypeParams(List<TypeParameter> params, TypeNames names, List<String> enclosing,
                                                Set<String> typeVars) {
        List<String> list = new ArrayList<>();
        for (TypeParameter p : params) {
            if (p.bounds().isEmpty()) {
                list.add(p.name());
            } else {
                List<String> bounds = new ArrayList<>();
                for (RawType b : p.bounds()) {
                    bounds.add(b.resolve(names, enclosing, typeVars));
                }
                list.add(p.name() + " extends " + String.join(" & ", bounds));
            }
        }
        return list;
    }

    private static void insertRelations(SymbolDb db, Decl d, TypeNames names) {
        if (d.id >= 0) {
            writeRelations(db, d, names);
        }
        for (Decl nested : d.nested) {
            insertRelations(db, nested, names);
        }
    }

    private static void writeRelations(SymbolDb db, Decl d, TypeNames names) {
        switch (d.kind) {
            case "CLASS":
                if (d.extendsTypes.isEmpty()) {
                    if (!d.fqn.equals("java.lang.Object")) {
                        db.insertRelation(d.id, new TypeRelation("EXTENDS", "java.lang.Object"));
                    }
                } else {
                    relation(db, d, names, "EXTENDS", d.extendsTypes);
                }
                relation(db, d, names, "IMPLEMENTS", d.implementsTypes);
                break;
            case "INTERFACE":
                relation(db, d, names, "EXTENDS", d.extendsTypes);
                break;
            case "ENUM":
                db.insertRelation(d.id, new TypeRelation("EXTENDS", "java.lang.Enum<" + d.fqn + ">"));
                relation(db, d, names, "IMPLEMENTS", d.implementsTypes);
                break;
            case "RECORD":
                db.insertRelation(d.id, new TypeRelation("EXTENDS", "java.lang.Record"));
                relation(db, d, names, "IMPLEMENTS", d.implementsTypes);
                break;
            default:
                db.insertRelation(d.id, new TypeRelation("IMPLEMENTS", "java.lang.annotation.Annotation"));
                break;
        }
    }

    private static void writeMembers(SymbolDb db, Decl d, TypeNames names) {
        boolean inInterface = isInterfaceLike(d);
        if (d.typeParams.stream().anyMatch(p -> !p.bounds().isEmpty())) {
            db.updateTypeParams(d.id, printTypeParams(d.typeParams, names, d.enclosing, d.typeVars));
        }

        // フィールド
        for (Field f : d.fields) {
            boolean constant = inInterface || f.kind().equals("ENUM_CONSTANT");
            db.insertField(d.id, new FieldInfo(d.fqn, f.kind(), f.name(),
                    f.type().resolve(names, d.enclosing, d.typeVars),
                    constant ? "public" : SourceShapes.access(f.mods()),
                    constant || f.mods().contains("static"), constant || f.mods().contains("final"), f.line()));
        }

        // メソッドとコンストラクタ
        boolean hasConstructor = false;
        for (Method m : d.methods) {
            hasConstructor |= m.constructor();
            Set<String> typeVars = new LinkedHashSet<>(d.typeVars);
            for (TypeParameter p : m.typeParams()) {
                typeVars.add(p.name());
            }
            List<String> params = new ArrayList<>();
            for (Parameter p : m.params()) {
                params.add(p.type().resolve(names, d.enclosing, typeVars));
            }
            boolean varargs = !m.params().isEmpty() && m.params().get(m.params().size() - 1).varargs();
            String access = inInterface && !m.mods().contains("private") ? "public" : SourceShapes.access(m.mods());
            if (m.constructor() && d.kind.equals("ENUM")) {
                access = "private";
            }
            boolean isAbstract = m.mods().contains("abstract") || (inInterface && !m.hasBody());
            db.insertMethod(d.id, new MethodInfo(d.fqn, m.constructor() ? "CONSTRUCTOR" : "METHOD",
                    m.constructor() ? d.simpleName : m.name(), params,
                    m.constructor() ? null : m.returnType().resolve(names, d.enclosing, typeVars),
                    printTypeParams(m.typeParams(), names, d.enclosing, typeVars), access,
                    m.mods().contains("static"), isAbstract, varargs, m.line()));
        }

        // 暗黙のメンバー
        if (d.kind.equals("CLASS") && !hasConstructor) {
            db.insertMethod(d.id, new MethodInfo(d.fqn, "CONSTRUCTOR", d.simpleName, Compat.listOf(), null, Compat.listOf(),
                    SourceShapes.access(d.mods), false, false, false, d.line));
        }
        if (d.kind.equals("ENUM")) {
            db.insertMethod(d.id, new MethodInfo(d.fqn, "METHOD", "values", Compat.listOf(), d.fqn + "[]", Compat.listOf(),
                    "public", true, false, false, d.line));
            db.insertMethod(d.id, new MethodInfo(d.fqn, "METHOD", "valueOf", Compat.listOf("java.lang.String"), d.fqn,
                    Compat.listOf(), "public", true, false, false, d.line));
        }
        if (d.kind.equals("RECORD")) {
            List<String> componentTypes = new ArrayList<>();
            for (Parameter c : d.recordComponents) {
                String type = c.type().resolve(names, d.enclosing, d.typeVars);
                componentTypes.add(type);
                db.insertField(d.id, new FieldInfo(d.fqn, "FIELD", c.name(), type, "private", false, true, d.line));
                boolean declared = d.methods.stream()
                        .anyMatch(m -> !m.constructor() && m.name().equals(c.name()) && m.params().isEmpty());
                if (!declared) {
                    db.insertMethod(d.id, new MethodInfo(d.fqn, "METHOD", c.name(), Compat.listOf(), type, Compat.listOf(),
                            "public", false, false, false, d.line));
                }
            }
            // record は equals / hashCode / toString も自分で宣言していることになる
            String[][] implicit = {{"equals", "java.lang.Object", "boolean"}, {"hashCode", null, "int"},
                    {"toString", null, "java.lang.String"}};
            for (String[] m : implicit) {
                int arity = m[1] == null ? 0 : 1;
                boolean declared = d.methods.stream()
                        .anyMatch(x -> !x.constructor() && x.name().equals(m[0]) && x.params().size() == arity);
                if (!declared) {
                    db.insertMethod(d.id, new MethodInfo(d.fqn, "METHOD", m[0],
                            m[1] == null ? Compat.listOf() : Compat.listOf(m[1]), m[2], Compat.listOf(), "public", false, false,
                            false, d.line));
                }
            }
            boolean canonicalDeclared = d.methods.stream()
                    .anyMatch(m -> m.constructor() && m.params().size() == d.recordComponents.size());
            if (!canonicalDeclared) {
                boolean varargs = !d.recordComponents.isEmpty()
                        && d.recordComponents.get(d.recordComponents.size() - 1).varargs();
                db.insertMethod(d.id, new MethodInfo(d.fqn, "CONSTRUCTOR", d.simpleName, componentTypes, null,
                        Compat.listOf(), SourceShapes.access(d.mods), false, false, varargs, d.line));
            }
        }
    }

    private static void relation(SymbolDb db, Decl d, TypeNames names, String relation, List<RawType> types) {
        // 親の型の名前は、この型の「外側」から見て解決する（自分の入れ子型は親の名前に使えるが、
        // 親をたどって探すと循環するため、囲んでいる型のうち自分を除いたものを渡す）
        List<String> outer = d.enclosing.subList(1, d.enclosing.size());
        for (RawType t : types) {
            db.insertRelation(d.id, new TypeRelation(relation, t.resolve(names, outer, d.typeVars)));
        }
    }
}
