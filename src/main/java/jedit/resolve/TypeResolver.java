package jedit.resolve;

import jedit.Compat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.JavaSource;
import jedit.parser.JavaParser;
import jedit.resolve.JavaType.ArrayType;
import jedit.resolve.JavaType.ClassType;
import jedit.resolve.JavaType.Lambda;
import jedit.resolve.JavaType.PackageRef;
import jedit.resolve.JavaType.Primitive;
import jedit.resolve.JavaType.TypeRef;
import jedit.resolve.JavaType.TypeVar;
import jedit.resolve.JavaType.Wildcard;
import jedit.resolve.Members.Candidate;
import jedit.resolve.Members.Lookup;
import jedit.symbols.FileContext;
import jedit.symbols.RawType;
import jedit.symbols.SourceShapes;
import jedit.symbols.SymbolDb;
import jedit.symbols.TypeInfo;
import jedit.symbols.TypeNames;

/**
 * シンボル表を使って、ソース 1 ファイルの式の型と、メソッド呼び出しの呼び出し先を決める。
 *
 * 方針: 決めきれないときは「不明」にする（間違った答えを返さない）。
 * ラムダ式の仮引数の型、代入先からの型の推論、ダイヤモンド（<>）の型引数は扱わない。
 */
public final class TypeResolver {
    static final String NO_RECEIVER = "レシーバー（呼び出される側の式）の型が不明";
    static final String NO_METHOD = "メソッドが見つからない";
    static final String NO_PARENT = "親の型がシンボル表にない";
    static final String NO_TYPE = "型がシンボル表にない";
    static final String LAMBDA_ARG = "ラムダ式・メソッド参照の実引数があり解決できない";
    static final String UNKNOWN_ARG = "実引数の型が不明";
    static final String AMBIGUOUS = "オーバーロードを 1 つに絞れない";
    static final String LOCAL_CLASS = "ローカルクラス・無名クラスのメンバー";
    static final String UNSUPPORTED = "対応していない書き方";

    private final SymbolDb db;
    private final Members members;
    private final Overloads overloads;

    public TypeResolver(SymbolDb db) {
        this.db = db;
        this.members = new Members(db);
        this.overloads = new Overloads(members);
    }

    /** ソースを解く。そのソース自身も、先にシンボル表に入れておくこと。 */
    public Resolution resolve(JavaSource source) {
        Walker walker = new Walker(source.tree());
        walker.run();
        return walker.result;
    }

    /** 有効範囲 1 つ。クラスの本体なら isClass が true。 */
    private static final class Frame {
        final Map<String, JavaType> vars = new HashMap<>();
        final Map<String, JavaType> patternVars = new HashMap<>();
        final Map<String, JavaType> typeVars = new LinkedHashMap<>();
        final Set<String> localTypes = new HashSet<>();
        boolean isClass;
        String fqn;                          // シンボル表にあるクラスなら完全修飾名。ローカル・無名クラスは null
        ClassType thisType;
        List<ClassType> supers = Compat.listOf();  // ローカル・無名クラスの親
        boolean incomplete;                  // ローカル・無名クラスで、親が分からない
        final Set<String> localMethods = new HashSet<>();
        final Set<String> localFields = new HashSet<>();
    }

    private final class Walker {
        final JavaParser.CompilationunitContext tree;
        final Resolution result = new Resolution();
        final List<Frame> frames = new ArrayList<>();
        final Map<String, JavaType> typeVarBounds = new HashMap<>();
        final Set<String> topLevels = new HashSet<>();
        FileContext file;
        TypeNames names;
        boolean lookupIncomplete;

        Walker(JavaParser.CompilationunitContext tree) {
            this.tree = tree;
        }

        void run() {
            file = FileContext.of(tree);
            names = new TypeNames(db, file);
            members.currentTopLevels = topLevels;
            push(new Frame());
            walkChildren(tree);
            pop();
        }

        // ------------------------------------------------------------ 有効範囲

        void push(Frame f) {
            frames.add(f);
        }

        void pop() {
            Frame f = frames.remove(frames.size() - 1);
            if (!f.typeVars.isEmpty()) {
                rebuildTypeVars();
            }
        }

        Frame top() {
            return frames.get(frames.size() - 1);
        }

        void rebuildTypeVars() {
            typeVarBounds.clear();
            for (Frame f : frames) {
                typeVarBounds.putAll(f.typeVars);
            }
        }

        void addTypeVars(Frame f, JavaParser.TypeParametersContext ctx) {
            List<SourceShapes.TypeParameter> params = SourceShapes.typeParameters(ctx);
            if (params.isEmpty()) {
                return;
            }
            for (SourceShapes.TypeParameter p : params) {
                f.typeVars.put(p.name(), JavaType.OBJECT);
            }
            rebuildTypeVars();
            for (SourceShapes.TypeParameter p : params) {
                if (!p.bounds().isEmpty()) {
                    f.typeVars.put(p.name(), resolveType(p.bounds().get(0)));
                }
            }
            rebuildTypeVars();
        }

        Frame nearestClass() {
            for (int i = frames.size() - 1; i >= 0; i--) {
                if (frames.get(i).isClass) {
                    return frames.get(i);
                }
            }
            return null;
        }

        List<String> enclosing() {
            List<String> list = new ArrayList<>();
            for (int i = frames.size() - 1; i >= 0; i--) {
                if (frames.get(i).isClass && frames.get(i).fqn != null) {
                    list.add(frames.get(i).fqn);
                }
            }
            return list;
        }

        boolean isLocalType(String name) {
            for (Frame f : frames) {
                if (f.localTypes.contains(name)) {
                    return true;
                }
            }
            return false;
        }

        void declare(String name, JavaType type) {
            top().vars.put(name, type);
            top().patternVars.remove(name);
        }

        // ------------------------------------------------------------ 型名

        JavaType resolveType(RawType raw) {
            String name = raw.name();
            if (name != null) {
                int dot = name.indexOf('.');
                String head = dot < 0 ? name : name.substring(0, dot);
                if ((dot < 0 && head.equals("var")) || isLocalType(head)) {
                    return JavaType.UNKNOWN;
                }
            }
            Set<String> vars = typeVarBounds.keySet();
            JavaType type = JavaType.parse(raw.resolve(names, enclosing(), vars), vars);
            if (raw.isDiamond() && type instanceof ClassType) {
                return new ClassType(((ClassType) type).fqn(), unknownArgs(((ClassType) type).fqn()));
            }
            return type;
        }

        List<JavaType> unknownArgs(String fqn) {
            List<JavaType> args = new ArrayList<>();
            for (int i = 0; i < members.typeParams(fqn).size(); i++) {
                args.add(JavaType.UNKNOWN);
            }
            return args;
        }

        List<JavaType> typeList(JavaParser.TypeListContext ctx) {
            List<JavaType> list = new ArrayList<>();
            for (JavaParser.TypeTypeContext t : ctx.typeType()) {
                list.add(resolveType(RawType.of(t)));
            }
            return list;
        }

        JavaType withDims(JavaType type, int dims) {
            for (int i = 0; i < dims; i++) {
                type = new ArrayType(type);
            }
            return type;
        }

        // ------------------------------------------------------------ 木をたどる

        void walkChildren(ParseTree node) {
            for (int i = 0; i < node.getChildCount(); i++) {
                walk(node.getChild(i));
            }
        }

        void walk(ParseTree n) {
            if (n instanceof TerminalNode) {
                return;
            }
            if (n instanceof JavaParser.ExpressionContext) {
                JavaParser.ExpressionContext e = (JavaParser.ExpressionContext) n;
                typeOf(e);
            } else if (n instanceof JavaParser.ClassDeclarationContext) {
                JavaParser.ClassDeclarationContext c = (JavaParser.ClassDeclarationContext) n;
                typeDecl(c, c.identifier().getText(), c.typeParameters());
            } else if (n instanceof JavaParser.InterfaceDeclarationContext) {
                JavaParser.InterfaceDeclarationContext c = (JavaParser.InterfaceDeclarationContext) n;
                typeDecl(c, c.identifier().getText(), c.typeParameters());
            } else if (n instanceof JavaParser.EnumDeclarationContext) {
                JavaParser.EnumDeclarationContext c = (JavaParser.EnumDeclarationContext) n;
                typeDecl(c, c.identifier().getText(), null);
            } else if (n instanceof JavaParser.RecordDeclarationContext) {
                JavaParser.RecordDeclarationContext c = (JavaParser.RecordDeclarationContext) n;
                typeDecl(c, c.identifier().getText(), c.typeParameters());
            } else if (n instanceof JavaParser.AnnotationTypeDeclarationContext) {
                JavaParser.AnnotationTypeDeclarationContext c = (JavaParser.AnnotationTypeDeclarationContext) n;
                typeDecl(c, c.identifier().getText(), null);
            } else if (n instanceof JavaParser.GenericMethodDeclarationContext) {
                JavaParser.GenericMethodDeclarationContext g = (JavaParser.GenericMethodDeclarationContext) n;
                withTypeParams(g.typeParameters(), g);
            } else if (n instanceof JavaParser.GenericConstructorDeclarationContext) {
                JavaParser.GenericConstructorDeclarationContext g = (JavaParser.GenericConstructorDeclarationContext) n;
                withTypeParams(g.typeParameters(), g);
            } else if (n instanceof JavaParser.GenericInterfaceMethodDeclarationContext) {
                JavaParser.GenericInterfaceMethodDeclarationContext g = (JavaParser.GenericInterfaceMethodDeclarationContext) n;
                withTypeParams(g.typeParameters(), g);
            } else if (n instanceof JavaParser.MethodDeclarationContext) {
                JavaParser.MethodDeclarationContext m = (JavaParser.MethodDeclarationContext) n;
                method(m, m.identifier().getText(), m.formalParameters(),
                        RawType.of(m.typeTypeOrVoid()).withExtraDims(RawType.countBrackets(m)));
            } else if (n instanceof JavaParser.InterfaceCommonBodyDeclarationContext) {
                JavaParser.InterfaceCommonBodyDeclarationContext m = (JavaParser.InterfaceCommonBodyDeclarationContext) n;
                method(m, m.identifier().getText(), m.formalParameters(),
                        RawType.of(m.typeTypeOrVoid()).withExtraDims(RawType.countBrackets(m)));
            } else if (n instanceof JavaParser.ConstructorDeclarationContext) {
                JavaParser.ConstructorDeclarationContext m = (JavaParser.ConstructorDeclarationContext) n;
                method(m, m.identifier().getText(), m.formalParameters(), null);
            } else if (n instanceof JavaParser.BlockContext || n instanceof JavaParser.SwitchLabeledRuleContext
                    || n instanceof JavaParser.CompactConstructorDeclarationContext) {
                push(new Frame());
                walkChildren(n);
                pop();
            } else if (n instanceof JavaParser.StatementContext) {
                JavaParser.StatementContext s = (JavaParser.StatementContext) n;
                statement(s);
            } else if (n instanceof JavaParser.LocalVariableDeclarationContext) {
                JavaParser.LocalVariableDeclarationContext d = (JavaParser.LocalVariableDeclarationContext) n;
                localVariable(d);
            } else if (n instanceof JavaParser.EnhancedForControlContext) {
                JavaParser.EnhancedForControlContext c = (JavaParser.EnhancedForControlContext) n;
                enhancedFor(c);
            } else if (n instanceof JavaParser.CatchClauseContext) {
                JavaParser.CatchClauseContext c = (JavaParser.CatchClauseContext) n;
                catchClause(c);
            } else if (n instanceof JavaParser.ResourceContext) {
                JavaParser.ResourceContext r = (JavaParser.ResourceContext) n;
                resource(r);
            } else if (n instanceof JavaParser.SwitchLabelContext) {
                JavaParser.SwitchLabelContext l = (JavaParser.SwitchLabelContext) n;
                if (l.typeType() != null && l.varName != null) {
                    top().patternVars.put(l.varName.getText(), resolveType(RawType.of(l.typeType())));
                } else {
                    walkChildren(l);
                }
            } else if (n instanceof JavaParser.PatternContext) {
                JavaParser.PatternContext p = (JavaParser.PatternContext) n;
                pattern(p);
            } else if (n instanceof JavaParser.EnumConstantContext) {
                JavaParser.EnumConstantContext c = (JavaParser.EnumConstantContext) n;
                enumConstant(c);
            } else {
                walkChildren(n);
            }
        }

        void withTypeParams(JavaParser.TypeParametersContext params, ParserRuleContext declaration) {
            Frame f = new Frame();
            push(f);
            addTypeVars(f, params);
            walkChildren(declaration);
            pop();
        }

        void typeDecl(ParserRuleContext decl, String simpleName, JavaParser.TypeParametersContext params) {
            Frame outer = nearestClass();
            boolean local = decl.getParent() instanceof JavaParser.LocalTypeDeclarationContext
                    || (outer != null && outer.fqn == null);
            Frame f = new Frame();
            f.isClass = true;
            if (local) {
                top().localTypes.add(simpleName);
            } else if (outer == null) {
                f.fqn = file.packageName().isEmpty() ? simpleName : file.packageName() + "." + simpleName;
                topLevels.add(f.fqn);
            } else {
                f.fqn = outer.fqn + "." + simpleName;
            }
            push(f);
            addTypeVars(f, params);
            if (f.fqn != null) {
                List<JavaType> args = new ArrayList<>();
                for (String name : f.typeVars.keySet()) {
                    args.add(new TypeVar(name));
                }
                f.thisType = new ClassType(f.fqn, args);
            } else {
                f.supers = localSupers(decl);
                collectLocalMembers(decl, f, true);
            }
            walkChildren(decl);
            pop();
        }

        List<ClassType> localSupers(ParserRuleContext decl) {
            List<RawType> raws = new ArrayList<>();
            List<ClassType> supers = new ArrayList<>();
            if (decl instanceof JavaParser.ClassDeclarationContext) {
                JavaParser.ClassDeclarationContext c = (JavaParser.ClassDeclarationContext) decl;
                if (c.EXTENDS() != null) {
                    raws.add(RawType.of(c.typeType()));
                } else {
                    supers.add(JavaType.OBJECT);
                }
                addTypes(raws, SourceShapes.typeListAfter(c, JavaParser.IMPLEMENTS));
            } else if (decl instanceof JavaParser.InterfaceDeclarationContext) {
                JavaParser.InterfaceDeclarationContext c = (JavaParser.InterfaceDeclarationContext) decl;
                addTypes(raws, SourceShapes.typeListAfter(c, JavaParser.EXTENDS));
            } else if (decl instanceof JavaParser.EnumDeclarationContext) {
                JavaParser.EnumDeclarationContext c = (JavaParser.EnumDeclarationContext) decl;
                supers.add(new ClassType("java.lang.Enum", Compat.listOf(JavaType.UNKNOWN)));
                addTypes(raws, SourceShapes.typeListAfter(c, JavaParser.IMPLEMENTS));
            } else if (decl instanceof JavaParser.RecordDeclarationContext) {
                JavaParser.RecordDeclarationContext c = (JavaParser.RecordDeclarationContext) decl;
                supers.add(new ClassType("java.lang.Record", Compat.listOf()));
                addTypes(raws, SourceShapes.typeListAfter(c, JavaParser.IMPLEMENTS));
            }
            for (RawType raw : raws) {
                if (resolveType(raw) instanceof ClassType) {
                    ClassType c = (ClassType) resolveType(raw);
                    supers.add(c);
                } else {
                    top().incomplete = true;
                }
            }
            return supers;
        }

        void addTypes(List<RawType> target, JavaParser.TypeListContext list) {
            if (list == null) {
                return;
            }
            for (JavaParser.TypeTypeContext t : list.typeType()) {
                target.add(RawType.of(t));
            }
        }

        /** ローカルクラス・無名クラスが自分で宣言しているメンバーの名前を集める。 */
        void collectLocalMembers(ParseTree node, Frame f, boolean root) {
            if (node instanceof JavaParser.BlockContext || node instanceof JavaParser.ExpressionContext
                    || node instanceof TerminalNode) {
                return;
            }
            if (!root && (node instanceof JavaParser.ClassDeclarationContext
                    || node instanceof JavaParser.InterfaceDeclarationContext
                    || node instanceof JavaParser.EnumDeclarationContext
                    || node instanceof JavaParser.RecordDeclarationContext
                    || node instanceof JavaParser.AnnotationTypeDeclarationContext)) {
                return;
            }
            if (node instanceof JavaParser.MethodDeclarationContext) {
                JavaParser.MethodDeclarationContext m = (JavaParser.MethodDeclarationContext) node;
                f.localMethods.add(m.identifier().getText());
            } else if (node instanceof JavaParser.InterfaceCommonBodyDeclarationContext) {
                JavaParser.InterfaceCommonBodyDeclarationContext m = (JavaParser.InterfaceCommonBodyDeclarationContext) node;
                f.localMethods.add(m.identifier().getText());
            } else if (node instanceof JavaParser.FieldDeclarationContext) {
                JavaParser.FieldDeclarationContext d = (JavaParser.FieldDeclarationContext) node;
                for (JavaParser.VariableDeclaratorContext v : d.variableDeclarators().variableDeclarator()) {
                    f.localFields.add(v.variableDeclaratorId().identifier().getText());
                }
            } else if (node instanceof JavaParser.ConstDeclarationContext) {
                JavaParser.ConstDeclarationContext d = (JavaParser.ConstDeclarationContext) node;
                for (JavaParser.ConstantDeclaratorContext v : d.constantDeclarator()) {
                    f.localFields.add(v.identifier().getText());
                }
            } else if (node instanceof JavaParser.RecordComponentContext) {
                JavaParser.RecordComponentContext c = (JavaParser.RecordComponentContext) node;
                f.localFields.add(c.identifier().getText());
                f.localMethods.add(c.identifier().getText());
            } else if (node instanceof JavaParser.EnumConstantContext) {
                JavaParser.EnumConstantContext c = (JavaParser.EnumConstantContext) node;
                f.localFields.add(c.identifier().getText());
            } else {
                for (int i = 0; i < node.getChildCount(); i++) {
                    collectLocalMembers(node.getChild(i), f, false);
                }
            }
        }

        void method(ParserRuleContext ctx, String name, JavaParser.FormalParametersContext formals,
                    RawType returnType) {
            Frame f = new Frame();
            push(f);
            List<SourceShapes.Parameter> params = SourceShapes.parameters(formals);
            List<String> paramTypes = new ArrayList<>();
            for (SourceShapes.Parameter p : params) {
                JavaType type = resolveType(p.type());
                f.vars.put(p.name(), type);
                paramTypes.add(type.toString());
            }
            Frame owner = nearestClass();
            if (owner != null && owner.fqn != null) {
                boolean varargs = !params.isEmpty() && params.get(params.size() - 1).varargs();
                result.signatures.put(ctx, new ResolvedMethod(owner.fqn, name, paramTypes,
                        returnType == null ? null : resolveType(returnType).toString(), "SOURCE",
                        returnType == null, isStatic(ctx), varargs));
            }
            walkChildren(ctx);
            pop();
        }

        boolean isStatic(ParserRuleContext ctx) {
            ParserRuleContext p = ctx.getParent();
            for (int depth = 0; depth < 4 && p != null; depth++, p = p.getParent()) {
                List<? extends ParserRuleContext> mods = null;
                if (p instanceof JavaParser.ClassBodyDeclarationContext) {
                    JavaParser.ClassBodyDeclarationContext c = (JavaParser.ClassBodyDeclarationContext) p;
                    mods = c.modifier();
                } else if (p instanceof JavaParser.InterfaceBodyDeclarationContext) {
                    JavaParser.InterfaceBodyDeclarationContext c = (JavaParser.InterfaceBodyDeclarationContext) p;
                    mods = c.modifier();
                } else if (p instanceof JavaParser.InterfaceMethodDeclarationContext) {
                    JavaParser.InterfaceMethodDeclarationContext c = (JavaParser.InterfaceMethodDeclarationContext) p;
                    mods = c.interfaceMethodModifier();
                } else if (p instanceof JavaParser.GenericInterfaceMethodDeclarationContext) {
                    JavaParser.GenericInterfaceMethodDeclarationContext c = (JavaParser.GenericInterfaceMethodDeclarationContext) p;
                    mods = c.interfaceMethodModifier();
                }
                if (mods != null && SourceShapes.modifiers(mods).contains("static")) {
                    return true;
                }
            }
            return false;
        }

        void statement(JavaParser.StatementContext s) {
            if (s.blockLabel != null) {
                walk(s.blockLabel);
                return;
            }
            Frame f = new Frame();
            push(f);
            walkChildren(s);
            pop();
            // instanceof のパターン変数は、文のあとでも見えることがある（if (!(o instanceof A a)) return; など）。
            // 同じ名前のフィールドがあり得るときは、どちらか決められないので不明にする
            for (Map.Entry<String, JavaType> e : f.patternVars.entrySet()) {
                top().patternVars.put(e.getKey(), mayBeField(e.getKey()) ? JavaType.UNKNOWN : e.getValue());
            }
        }

        boolean mayBeField(String name) {
            if (file.staticSingleImports().containsKey(name) || !file.staticOnDemandImports().isEmpty()) {
                return true;
            }
            for (Frame f : frames) {
                if (f.isClass && (classField(f, name) != null || lookupIncomplete)) {
                    return true;
                }
            }
            return false;
        }

        void localVariable(JavaParser.LocalVariableDeclarationContext d) {
            if (d.VAR() != null) {
                declare(d.identifier().getText(), variableType(typeOf(d.expression())));
                return;
            }
            JavaType base = resolveType(RawType.of(d.typeType()));
            for (JavaParser.VariableDeclaratorContext v : d.variableDeclarators().variableDeclarator()) {
                JavaParser.VariableDeclaratorIdContext id = v.variableDeclaratorId();
                declare(id.identifier().getText(), withDims(base, RawType.countBrackets(id)));
                if (v.variableInitializer() != null) {
                    walk(v.variableInitializer());
                }
            }
        }

        /** var で宣言した変数の型。 */
        JavaType variableType(JavaType initializer) {
            if (initializer instanceof JavaType.Null || initializer instanceof Lambda
                    || initializer instanceof TypeRef || initializer instanceof PackageRef) {
                return JavaType.UNKNOWN;
            }
            return initializer.upperBound();
        }

        void enhancedFor(JavaParser.EnhancedForControlContext c) {
            JavaType iterable = typeOf(c.expression());
            JavaParser.VariableDeclaratorIdContext id = c.variableDeclaratorId();
            JavaType type = c.typeType() != null
                    ? withDims(resolveType(RawType.of(c.typeType())), RawType.countBrackets(id))
                    : elementType(iterable);
            declare(id.identifier().getText(), type);
        }

        JavaType elementType(JavaType iterable) {
            JavaType type = receiverForm(iterable);
            if (type instanceof ArrayType) {
                ArrayType a = (ArrayType) type;
                return a.component();
            }
            ClassType seen = members.asSuper(type, "java.lang.Iterable");
            if (seen == null) {
                return JavaType.UNKNOWN;
            }
            return seen.args().isEmpty() ? JavaType.OBJECT : seen.args().get(0).upperBound();
        }

        void catchClause(JavaParser.CatchClauseContext c) {
            List<JavaType> types = new ArrayList<>();
            for (JavaParser.QualifiedNameContext q : c.catchType().qualifiedName()) {
                types.add(resolveType(RawType.named(q.getText())));
            }
            push(new Frame());
            declare(c.identifier().getText(), types.size() == 1 ? types.get(0) : commonSuperclass(types));
            walk(c.block());
            pop();
        }

        /** すべての型に共通するスーパークラス（マルチキャッチの変数の型として使う）。 */
        JavaType commonSuperclass(List<JavaType> types) {
            JavaType candidate = types.get(0);
            for (int guard = 0; guard < 50 && candidate instanceof ClassType; guard++) {
                boolean all = true;
                for (JavaType t : types) {
                    if (members.subtype(t, (ClassType) candidate) != Members.Fit.YES) {
                        all = false;
                        break;
                    }
                }
                if (all) {
                    return (ClassType) candidate;
                }
                if (((ClassType) candidate).equals(JavaType.OBJECT)) {
                    break;
                }
                candidate = members.superclass((ClassType) candidate);
            }
            return JavaType.UNKNOWN;
        }

        void resource(JavaParser.ResourceContext r) {
            if (r.expression() == null) {
                return;
            }
            JavaType value = typeOf(r.expression());
            if (r.VAR() != null) {
                declare(r.identifier().getText(), variableType(value));
            } else {
                JavaParser.VariableDeclaratorIdContext id = r.variableDeclaratorId();
                declare(id.identifier().getText(),
                        resolveType(RawType.ofClassType(r.classOrInterfaceType().classType())));
            }
        }

        void pattern(JavaParser.PatternContext p) {
            if (p.variableDeclarators() == null) {
                walkChildren(p);
                return;
            }
            JavaType base = resolveType(RawType.of(p.typeType()));
            for (JavaParser.VariableDeclaratorContext v : p.variableDeclarators().variableDeclarator()) {
                JavaParser.VariableDeclaratorIdContext id = v.variableDeclaratorId();
                top().patternVars.put(id.identifier().getText(), withDims(base, RawType.countBrackets(id)));
                top().vars.remove(id.identifier().getText());
            }
        }

        void enumConstant(JavaParser.EnumConstantContext c) {
            if (c.arguments() != null) {
                walk(c.arguments());
            }
            if (c.classBody() != null) {
                Frame owner = nearestClass();
                anonymousBody(c.classBody(), owner == null ? null : owner.thisType);
            }
        }

        void anonymousBody(JavaParser.ClassBodyContext body, JavaType superType) {
            Frame f = new Frame();
            f.isClass = true;
            if (superType instanceof ClassType) {
                ClassType c = (ClassType) superType;
                f.supers = Compat.listOf(c);
            } else {
                f.incomplete = true;
            }
            collectLocalMembers(body, f, true);
            push(f);
            walkChildren(body);
            pop();
        }

        // ------------------------------------------------------------ 名前

        /** クラスの有効範囲 f で見えるフィールドの型。なければ null（見落としがあり得るなら lookupIncomplete）。 */
        JavaType classField(Frame f, String name) {
            lookupIncomplete = false;
            if (f.fqn != null) {
                Lookup<JavaType> lookup = members.field(f.thisType, name, false);
                lookupIncomplete = lookup.value() == null && !lookup.complete();
                return lookup.value();
            }
            if (f.localFields.contains(name)) {
                return JavaType.UNKNOWN;
            }
            boolean incomplete = f.incomplete;
            for (ClassType s : f.supers) {
                Lookup<JavaType> lookup = members.field(s, name, false);
                if (lookup.value() != null) {
                    return lookup.value();
                }
                incomplete |= !lookup.complete();
            }
            lookupIncomplete = incomplete;
            return null;
        }

        /** 変数（ローカル変数、仮引数、フィールド）としての型。変数でなければ null。 */
        JavaType lookupVariable(String name) {
            for (int i = frames.size() - 1; i >= 0; i--) {
                Frame f = frames.get(i);
                JavaType type = f.vars.get(name);
                if (type == null) {
                    type = f.patternVars.get(name);
                }
                if (type != null) {
                    lookupIncomplete = false;
                    return type;
                }
                if (!f.isClass) {
                    continue;
                }
                type = classField(f, name);
                if (type != null || lookupIncomplete) {
                    return type;
                }
            }
            lookupIncomplete = false;
            return null;
        }

        /** 単独の名前が指すもの: 変数、static import したフィールド、型、パッケージの順に探す。 */
        JavaType nameType(String name) {
            JavaType variable = lookupVariable(name);
            if (variable != null) {
                return variable;
            }
            boolean unsure = lookupIncomplete;
            if (!unsure) {
                for (String type : file.staticSingleImports().getOrDefault(name, Compat.listOf())) {
                    Lookup<JavaType> lookup = members.field(new ClassType(type, Compat.listOf()), name, true);
                    if (lookup.value() != null) {
                        return lookup.value();
                    }
                    unsure |= !lookup.complete();
                }
                for (String type : file.staticOnDemandImports()) {
                    Lookup<JavaType> lookup = members.field(new ClassType(type, Compat.listOf()), name, true);
                    if (lookup.value() != null) {
                        return lookup.value();
                    }
                    unsure |= !lookup.complete();
                }
            }
            if (isLocalType(name)) {
                return JavaType.UNKNOWN;
            }
            if (unsure && !Character.isUpperCase(name.charAt(0))) {
                return JavaType.UNKNOWN; // 表にない親から受け継いだフィールドかもしれない
            }
            String fqn = names.resolve(name, enclosing());
            if (fqn != null) {
                return new TypeRef(fqn);
            }
            return unsure ? JavaType.UNKNOWN : new PackageRef(name);
        }

        /** 受け手として使える形にする: 型変数は境界に、ワイルドカードは上限に直す。 */
        JavaType receiverForm(JavaType type) {
            JavaType t = type.upperBound();
            for (int guard = 0; guard < 5 && t instanceof TypeVar; guard++) {
                t = typeVarBounds.getOrDefault(((TypeVar) t).name(), JavaType.OBJECT).upperBound();
            }
            return t instanceof TypeVar ? JavaType.OBJECT : t;
        }

        /** qualifier.name が指すもの。 */
        JavaType member(JavaType qualifier, String name) {
            if (qualifier instanceof PackageRef) {
                PackageRef p = (PackageRef) qualifier;
                String full = p.name() + "." + name;
                return db.type(full) != null ? new TypeRef(full) : new PackageRef(full);
            }
            if (qualifier instanceof TypeRef) {
                TypeRef t = (TypeRef) qualifier;
                Lookup<JavaType> lookup = members.field(new ClassType(t.fqn(), Compat.listOf()), name, true);
                if (lookup.value() != null) {
                    return lookup.value();
                }
                String nested = members.memberType(t.fqn(), name);
                return nested != null ? new TypeRef(nested) : JavaType.UNKNOWN;
            }
            JavaType type = receiverForm(qualifier);
            if (type instanceof ArrayType) {
                return name.equals("length") ? JavaType.INT : JavaType.UNKNOWN;
            }
            if (type instanceof ClassType) {
                ClassType c = (ClassType) type;
                JavaType field = members.field(c, name, false).value();
                return field != null ? field : JavaType.UNKNOWN;
            }
            return JavaType.UNKNOWN;
        }

        JavaType superType(Frame f) {
            if (f == null) {
                return JavaType.UNKNOWN;
            }
            if (f.fqn != null) {
                ClassType s = members.superclass(f.thisType);
                return s != null ? s : JavaType.UNKNOWN;
            }
            return f.supers.isEmpty() ? JavaType.UNKNOWN : f.supers.get(0);
        }

        // ------------------------------------------------------------ 式

        JavaType typeOf(JavaParser.ExpressionContext e) {
            JavaType known = result.types.get(e);
            if (known != null) {
                return known;
            }
            JavaType type = compute(e);
            result.types.put(e, type);
            return type;
        }

        JavaType compute(JavaParser.ExpressionContext e) {
            if (e instanceof JavaParser.PrimaryExpressionContext) {
                JavaParser.PrimaryExpressionContext p = (JavaParser.PrimaryExpressionContext) e;
                return primary(p.primary());
            }
            if (e instanceof JavaParser.MemberReferenceExpressionContext) {
                JavaParser.MemberReferenceExpressionContext m = (JavaParser.MemberReferenceExpressionContext) e;
                return memberReference(m);
            }
            if (e instanceof JavaParser.MethodCallExpressionContext) {
                JavaParser.MethodCallExpressionContext m = (JavaParser.MethodCallExpressionContext) e;
                JavaParser.MethodCallContext call = m.methodCall();
                Frame owner = nearestClass();
                if (call.THIS() != null) {
                    return constructorCall(call, owner == null || owner.thisType == null
                            ? JavaType.UNKNOWN : owner.thisType, call.arguments());
                }
                if (call.SUPER() != null) {
                    return constructorCall(call, superType(owner), call.arguments());
                }
                return call(call, null, call.identifier().getText(), call.arguments(), Compat.listOf());
            }
            if (e instanceof JavaParser.SquareBracketExpressionContext) {
                JavaParser.SquareBracketExpressionContext s = (JavaParser.SquareBracketExpressionContext) e;
                JavaType array = typeOf(s.expression(0));
                typeOf(s.expression(1));
                return array instanceof ArrayType ? ((ArrayType) array).component() : JavaType.UNKNOWN;
            }
            if (e instanceof JavaParser.ObjectCreationExpressionContext) {
                JavaParser.ObjectCreationExpressionContext o = (JavaParser.ObjectCreationExpressionContext) e;
                return creation(o.creator());
            }
            if (e instanceof JavaParser.CastExpressionContext) {
                JavaParser.CastExpressionContext c = (JavaParser.CastExpressionContext) e;
                typeOf(c.expression());
                return resolveType(RawType.of(c.typeType(0)));
            }
            if (e instanceof JavaParser.InstanceOfOperatorExpressionContext) {
                JavaParser.InstanceOfOperatorExpressionContext i = (JavaParser.InstanceOfOperatorExpressionContext) e;
                typeOf(i.expression());
                if (i.pattern() != null) {
                    walk(i.pattern());
                } else if (RawType.instanceofVariable(i.typeType()) != null) {
                    String name = RawType.instanceofVariable(i.typeType());
                    top().patternVars.put(name, resolveType(RawType.ofInstanceofType(i.typeType())));
                    top().vars.remove(name);
                }
                return JavaType.BOOLEAN;
            }
            if (e instanceof JavaParser.PostIncrementDecrementOperatorExpressionContext) {
                JavaParser.PostIncrementDecrementOperatorExpressionContext p = (JavaParser.PostIncrementDecrementOperatorExpressionContext) e;
                return typeOf(p.expression());
            }
            if (e instanceof JavaParser.UnaryOperatorExpressionContext) {
                JavaParser.UnaryOperatorExpressionContext u = (JavaParser.UnaryOperatorExpressionContext) e;
                JavaType operand = typeOf(u.expression());
                String op = u.prefix.getText();
                if (op.equals("!")) {
                    return JavaType.BOOLEAN;
                }
                return op.equals("++") || op.equals("--") ? operand : unaryPromote(operand);
            }
            if (e instanceof JavaParser.BinaryOperatorExpressionContext) {
                JavaParser.BinaryOperatorExpressionContext b = (JavaParser.BinaryOperatorExpressionContext) e;
                JavaType left = typeOf(b.expression(0));
                JavaType right = typeOf(b.expression(1));
                return binary(b.bop == null ? "<<" : b.bop.getText(), left, right);
            }
            if (e instanceof JavaParser.TernaryExpressionContext) {
                JavaParser.TernaryExpressionContext t = (JavaParser.TernaryExpressionContext) e;
                typeOf(t.expression(0));
                return ternary(typeOf(t.expression(1)), typeOf(t.expression(2)));
            }
            if (e instanceof JavaParser.ExpressionLambdaContext) {
                JavaParser.ExpressionLambdaContext l = (JavaParser.ExpressionLambdaContext) e;
                return lambda(l.lambdaExpression());
            }
            if (e instanceof JavaParser.MethodReferenceExpressionContext) {
                walkChildren(e);
                return new Lambda(-1);
            }
            walkChildren(e); // switch 式など
            return JavaType.UNKNOWN;
        }

        JavaType primary(JavaParser.PrimaryContext p) {
            if (p.expression() != null) {
                return typeOf(p.expression());
            }
            if (p.nonWildcardTypeArguments() != null) {
                if (p.explicitGenericInvocationSuffix() != null) {
                    return genericSuffix(p.explicitGenericInvocationSuffix(), null,
                            typeList(p.nonWildcardTypeArguments().typeList()));
                }
                walk(p.arguments());
                return JavaType.VOID;
            }
            if (p.THIS() != null) {
                Frame owner = nearestClass();
                return owner != null && owner.thisType != null ? owner.thisType : JavaType.UNKNOWN;
            }
            if (p.SUPER() != null) {
                return superType(nearestClass());
            }
            if (p.literal() != null) {
                return literal(p.literal());
            }
            if (p.identifier() != null) {
                return nameType(p.identifier().getText());
            }
            JavaType type = resolveType(RawType.of(p.typeTypeOrVoid()));
            return new ClassType("java.lang.Class", Compat.listOf(Members.box(type)));
        }

        JavaType literal(JavaParser.LiteralContext l) {
            String text = l.getText();
            char last = Character.toLowerCase(text.charAt(text.length() - 1));
            if (l.integerLiteral() != null) {
                return last == 'l' ? JavaType.LONG : JavaType.INT;
            }
            if (l.floatLiteral() != null) {
                return last == 'f' ? JavaType.FLOAT : JavaType.DOUBLE;
            }
            if (l.CHAR_LITERAL() != null) {
                return JavaType.CHAR;
            }
            if (l.BOOL_LITERAL() != null) {
                return JavaType.BOOLEAN;
            }
            return l.NULL_LITERAL() != null ? JavaType.NULL : JavaType.STRING;
        }

        JavaType memberReference(JavaParser.MemberReferenceExpressionContext m) {
            JavaType qualifier = typeOf(m.expression());
            if (m.methodCall() != null) {
                JavaParser.MethodCallContext call = m.methodCall();
                if (call.identifier() == null) {
                    return unresolved(call, argTypes(call.arguments()), UNSUPPORTED, qualifier);
                }
                return call(call, qualifier, call.identifier().getText(), call.arguments(), Compat.listOf());
            }
            if (m.identifier() != null) {
                return member(qualifier, m.identifier().getText());
            }
            if (m.THIS() != null) {
                if (qualifier instanceof TypeRef) {
                    TypeRef t = (TypeRef) qualifier;
                    for (Frame f : frames) {
                        if (f.isClass && t.fqn().equals(f.fqn)) {
                            return f.thisType;
                        }
                    }
                }
                return JavaType.UNKNOWN;
            }
            if (m.innerCreator() != null) {
                JavaParser.InnerCreatorContext inner = m.innerCreator();
                JavaType type = JavaType.UNKNOWN;
                if (receiverForm(qualifier) instanceof ClassType) {
                    ClassType outer = (ClassType) receiverForm(qualifier);
                    String fqn = members.memberType(outer.fqn(), inner.identifier().getText());
                    if (fqn != null) {
                        JavaParser.NonWildcardTypeArgumentsOrDiamondContext a =
                                inner.nonWildcardTypeArgumentsOrDiamond();
                        type = new ClassType(fqn, a == null ? Compat.listOf()
                                : a.nonWildcardTypeArguments() == null ? unknownArgs(fqn)
                                : typeList(a.nonWildcardTypeArguments().typeList()));
                    }
                }
                return newObject(inner, type, inner.classCreatorRest());
            }
            if (m.superSuffix() != null) {
                return superSuffix(m.superSuffix(), qualifiedSuper(qualifier));
            }
            if (m.explicitGenericInvocation() != null) {
                JavaParser.ExplicitGenericInvocationContext g = m.explicitGenericInvocation();
                return genericSuffix(g.explicitGenericInvocationSuffix(), qualifier,
                        typeList(g.nonWildcardTypeArguments().typeList()));
            }
            return JavaType.UNKNOWN;
        }

        /** X.super の型: X が囲んでいるクラスならそのスーパークラス、そうでなければ親インターフェース X。 */
        JavaType qualifiedSuper(JavaType qualifier) {
            if (!(qualifier instanceof TypeRef)) {
                return JavaType.UNKNOWN;
            }
            TypeRef t = (TypeRef) qualifier;
            for (Frame f : frames) {
                if (f.isClass && t.fqn().equals(f.fqn)) {
                    return superType(f);
                }
            }
            Frame owner = nearestClass();
            if (owner != null && owner.thisType != null) {
                ClassType seen = members.asSuper(owner.thisType, t.fqn());
                if (seen != null) {
                    return seen;
                }
            }
            return new ClassType(t.fqn(), Compat.listOf());
        }

        JavaType superSuffix(JavaParser.SuperSuffixContext s, JavaType receiver) {
            if (s.identifier() != null && s.arguments() != null) {
                List<JavaType> explicit = new ArrayList<>();
                if (s.typeArguments() != null) {
                    for (RawType raw : RawType.ofTypeArguments(s.typeArguments())) {
                        explicit.add(resolveType(raw));
                    }
                }
                return call(s, receiver, s.identifier().getText(), s.arguments(), explicit);
            }
            if (s.identifier() != null) {
                return member(receiver, s.identifier().getText());
            }
            walk(s.arguments());
            return JavaType.VOID;
        }

        JavaType genericSuffix(JavaParser.ExplicitGenericInvocationSuffixContext suffix, JavaType receiver,
                               List<JavaType> explicit) {
            if (suffix.identifier() != null) {
                return call(suffix, receiver, suffix.identifier().getText(), suffix.arguments(), explicit);
            }
            return superSuffix(suffix.superSuffix(), superType(nearestClass()));
        }

        JavaType lambda(JavaParser.LambdaExpressionContext l) {
            Frame f = new Frame();
            push(f);
            JavaParser.LambdaParametersContext params = l.lambdaParameters();
            int arity;
            if (params.formalParameterList() != null) {
                List<JavaParser.FormalParameterContext> list = params.formalParameterList().formalParameter();
                arity = list.size();
                for (JavaParser.FormalParameterContext p : list) {
                    SourceShapes.Parameter parameter = SourceShapes.parameter(p);
                    f.vars.put(parameter.name(), resolveType(parameter.type()));
                }
            } else if (params.lambdaLVTIList() != null) {
                List<JavaParser.LambdaLVTIParameterContext> list = params.lambdaLVTIList().lambdaLVTIParameter();
                arity = list.size();
                for (JavaParser.LambdaLVTIParameterContext p : list) {
                    f.vars.put(p.identifier().getText(), JavaType.UNKNOWN);
                }
            } else {
                arity = params.identifier().size();
                for (JavaParser.IdentifierContext id : params.identifier()) {
                    f.vars.put(id.getText(), JavaType.UNKNOWN);
                }
            }
            walkChildren(l.lambdaBody());
            pop();
            return new Lambda(arity);
        }

        // ------------------------------------------------------------ 演算

        /** 数値として扱うときのプリミティブ型（ラッパー型は外す）。数値でなければ null。 */
        String numeric(JavaType type) {
            Primitive p = type instanceof Primitive ? ((Primitive) type) : Members.unbox(type);
            return p == null || p.name().equals("boolean") || p.name().equals("void") ? null : p.name();
        }

        JavaType unaryPromote(JavaType type) {
            String n = numeric(type);
            if (n == null) {
                return JavaType.UNKNOWN;
            }
            return n.equals("long") || n.equals("float") || n.equals("double") ? new Primitive(n) : JavaType.INT;
        }

        JavaType promote(JavaType left, JavaType right) {
            String a = numeric(left);
            String b = numeric(right);
            if (a == null || b == null) {
                return JavaType.UNKNOWN;
            }
            for (String wide : Compat.listOf("double", "float", "long")) {
                if (a.equals(wide) || b.equals(wide)) {
                    return new Primitive(wide);
                }
            }
            return JavaType.INT;
        }

        boolean isBoolean(JavaType type) {
            return type.equals(JavaType.BOOLEAN)
                    || (type instanceof ClassType && ((ClassType) type).fqn().equals("java.lang.Boolean"));
        }

        JavaType binary(String op, JavaType left, JavaType right) {
            switch (op) {
                case "==":
                case "!=":
                case "<":
                case ">":
                case "<=":
                case ">=":
                case "&&":
                case "||":
                    return JavaType.BOOLEAN;
                case "+":
                    return left.equals(JavaType.STRING) || right.equals(JavaType.STRING)
                            ? JavaType.STRING : promote(left, right);
                case "-":
                case "*":
                case "/":
                case "%":
                    return promote(left, right);
                case "<<":
                    return unaryPromote(left);
                case "&":
                case "|":
                case "^":
                    return isBoolean(left) && isBoolean(right) ? JavaType.BOOLEAN : promote(left, right);
                default: // 代入と複合代入: 左辺の型
                    return left instanceof TypeRef || left instanceof PackageRef ? JavaType.UNKNOWN : left;
            }
        }

        JavaType ternary(JavaType a, JavaType b) {
            if (!isValue(a) || !isValue(b)) {
                return JavaType.UNKNOWN;
            }
            if (a.equals(b)) {
                return a;
            }
            if (a instanceof JavaType.Null) {
                return Members.box(b);
            }
            if (b instanceof JavaType.Null) {
                return Members.box(a);
            }
            if (a instanceof Primitive || b instanceof Primitive) {
                if (a.equals(Members.unbox(b))) {
                    return a;
                }
                if (b.equals(Members.unbox(a))) {
                    return b;
                }
                Set<String> wide = Compat.setOf("int", "long", "float", "double");
                return a instanceof Primitive && b instanceof Primitive
                        && wide.contains(((Primitive) a).name()) && wide.contains(((Primitive) b).name()) ? promote(a, b) : JavaType.UNKNOWN;
            }
            Map<String, JavaType> bounds = typeVarBounds;
            if (members.subtype(a.erasure(bounds), b.erasure(bounds)) == Members.Fit.YES) {
                return b;
            }
            if (members.subtype(b.erasure(bounds), a.erasure(bounds)) == Members.Fit.YES) {
                return a;
            }
            return JavaType.UNKNOWN;
        }

        boolean isValue(JavaType t) {
            return !(t instanceof JavaType.Unknown || t instanceof TypeRef || t instanceof PackageRef
                    || t instanceof Lambda);
        }

        // ------------------------------------------------------------ 呼び出し

        List<JavaType> argTypes(JavaParser.ArgumentsContext args) {
            List<JavaType> list = new ArrayList<>();
            if (args != null && args.expressionList() != null) {
                for (JavaParser.ExpressionContext e : args.expressionList().expression()) {
                    list.add(typeOf(e).upperBound());
                }
            }
            return list;
        }

        JavaType record(ParserRuleContext ctx, ResolvedMethod target, JavaType type, JavaType receiver,
                        String reason) {
            String text = ctx.getText();
            result.calls.put(ctx, new Resolution.Call(target, type, receiver, reason, ctx.getStart().getLine(),
                    text.length() > 100 ? text.substring(0, 100) + "..." : text));
            result.callOrder.add(ctx);
            return type;
        }

        JavaType unresolved(ParserRuleContext ctx, List<JavaType> args, String reason, JavaType receiver) {
            return record(ctx, null, JavaType.UNKNOWN, receiver, reason);
        }

        JavaType call(ParserRuleContext ctx, JavaType receiver, String name, JavaParser.ArgumentsContext argsCtx,
                      List<JavaType> explicit) {
            List<JavaType> args = argTypes(argsCtx);
            if (receiver == null) {
                return unqualifiedCall(ctx, name, args, explicit);
            }
            if (receiver instanceof TypeRef) {
                TypeRef t = (TypeRef) receiver;
                ClassType type = new ClassType(t.fqn(), Compat.listOf());
                return finish(ctx, members.methods(type, name, true), args, explicit, type);
            }
            JavaType type = receiverForm(receiver);
            if (type instanceof ArrayType) {
                return finish(ctx, members.methods(JavaType.OBJECT, name, false), args, explicit, type);
            }
            if (type instanceof ClassType) {
                ClassType c = (ClassType) type;
                return finish(ctx, members.methods(c, name, false), args, explicit, c);
            }
            return unresolved(ctx, args, NO_RECEIVER, receiver);
        }

        JavaType unqualifiedCall(ParserRuleContext ctx, String name, List<JavaType> args, List<JavaType> explicit) {
            for (int i = frames.size() - 1; i >= 0; i--) {
                Frame f = frames.get(i);
                if (!f.isClass) {
                    continue;
                }
                Lookup<List<Candidate>> lookup;
                JavaType receiver;
                if (f.fqn != null) {
                    lookup = members.methods(f.thisType, name, false);
                    receiver = f.thisType;
                } else {
                    if (f.localMethods.contains(name)) {
                        return unresolved(ctx, args, LOCAL_CLASS, null);
                    }
                    lookup = merge(f.supers, name, f.incomplete);
                    receiver = f.supers.isEmpty() ? null : f.supers.get(0);
                }
                if (!lookup.value().isEmpty() || !lookup.complete()) {
                    return finish(ctx, lookup, args, explicit, receiver);
                }
            }
            List<ClassType> imported = new ArrayList<>();
            for (String type : file.staticSingleImports().getOrDefault(name, Compat.listOf())) {
                imported.add(new ClassType(type, Compat.listOf()));
            }
            Lookup<List<Candidate>> lookup = mergeStatic(imported, name);
            if (lookup.value().isEmpty() && lookup.complete()) {
                imported.clear();
                for (String type : file.staticOnDemandImports()) {
                    imported.add(new ClassType(type, Compat.listOf()));
                }
                lookup = mergeStatic(imported, name);
            }
            return finish(ctx, lookup, args, explicit, null);
        }

        Lookup<List<Candidate>> merge(List<ClassType> types, String name, boolean incomplete) {
            Map<String, Candidate> byKey = new LinkedHashMap<>();
            boolean complete = !incomplete;
            for (ClassType type : types) {
                Lookup<List<Candidate>> lookup = members.methods(type, name, false);
                complete &= lookup.complete();
                for (Candidate c : lookup.value()) {
                    byKey.putIfAbsent(c.info().owner() + c.erasedParams(), c);
                }
            }
            return new Lookup<>(new ArrayList<>(byKey.values()), complete);
        }

        Lookup<List<Candidate>> mergeStatic(List<ClassType> types, String name) {
            Map<String, Candidate> byKey = new LinkedHashMap<>();
            boolean complete = true;
            for (ClassType type : types) {
                Lookup<List<Candidate>> lookup = members.methods(type, name, true);
                complete &= lookup.complete();
                for (Candidate c : lookup.value()) {
                    if (c.info().isStatic()) {
                        byKey.putIfAbsent(c.info().owner() + c.erasedParams(), c);
                    }
                }
            }
            return new Lookup<>(new ArrayList<>(byKey.values()), complete);
        }

        JavaType finish(ParserRuleContext ctx, Lookup<List<Candidate>> lookup, List<JavaType> args,
                        List<JavaType> explicit, JavaType receiver) {
            if (lookup.value().isEmpty()) {
                return unresolved(ctx, args, lookup.complete() ? NO_METHOD : NO_PARENT, receiver);
            }
            Candidate c = overloads.select(lookup.value(), args, lookup.complete(),
                    receiver instanceof ClassType ? ((ClassType) receiver).fqn() : null, typeVarBounds);
            if (c == null) {
                return unresolved(ctx, args, failureReason(args, lookup.complete()), receiver);
            }
            JavaType type;
            boolean objectMethod = c.info().owner().equals("java.lang.Object") && args.isEmpty();
            if (objectMethod && c.info().name().equals("getClass") && receiver != null) {
                type = new ClassType("java.lang.Class",
                        Compat.listOf(new Wildcard("extends", receiver.erasure(typeVarBounds))));
            } else if (objectMethod && c.info().name().equals("clone") && receiver instanceof ArrayType) {
                type = receiver;
            } else {
                type = overloads.returnType(c, args, explicit, byVarargs(c, args), !standalone(ctx));
            }
            return record(ctx, resolved(c), type, receiver, null);
        }

        /** 呼び出しの式が、渡す先の型に左右されない場所（受け手、式文、var の初期値など）にあるか。 */
        boolean standalone(ParserRuleContext callCtx) {
            ParserRuleContext e = callCtx;
            while (!(e instanceof JavaParser.ExpressionContext)) {
                e = e.getParent();
            }
            ParserRuleContext p = e.getParent();
            while (p instanceof JavaParser.PrimaryContext) { // かっこで囲まれている
                e = p.getParent();
                p = e.getParent();
            }
            if (p instanceof JavaParser.MemberReferenceExpressionContext) {
                JavaParser.MemberReferenceExpressionContext m = (JavaParser.MemberReferenceExpressionContext) p;
                return m.expression() == e;
            }
            if (p instanceof JavaParser.StatementContext) {
                JavaParser.StatementContext s = (JavaParser.StatementContext) p;
                return s.statementExpression == e;
            }
            if (p instanceof JavaParser.LocalVariableDeclarationContext) {
                JavaParser.LocalVariableDeclarationContext d = (JavaParser.LocalVariableDeclarationContext) p;
                return d.VAR() != null;
            }
            if (p instanceof JavaParser.ResourceContext) {
                JavaParser.ResourceContext r = (JavaParser.ResourceContext) p;
                return r.VAR() != null;
            }
            if (p instanceof JavaParser.BinaryOperatorExpressionContext) {
                JavaParser.BinaryOperatorExpressionContext b = (JavaParser.BinaryOperatorExpressionContext) p;
                return !(b.bop != null && b.bop.getText().equals("=") && b.expression(1) == e);
            }
            return p instanceof JavaParser.EnhancedForControlContext
                    || p instanceof JavaParser.SquareBracketExpressionContext
                    || p instanceof JavaParser.UnaryOperatorExpressionContext
                    || p instanceof JavaParser.PostIncrementDecrementOperatorExpressionContext
                    || p instanceof JavaParser.InstanceOfOperatorExpressionContext
                    || p instanceof JavaParser.CastExpressionContext
                    || p instanceof JavaParser.MethodReferenceExpressionContext;
        }

        boolean byVarargs(Candidate c, List<JavaType> args) {
            if (!c.info().isVarargs()) {
                return false;
            }
            if (args.size() != c.params().size()) {
                return true;
            }
            JavaType last = args.get(args.size() - 1);
            return !(last instanceof ArrayType || last instanceof JavaType.Null);
        }

        String failureReason(List<JavaType> args, boolean complete) {
            if (!complete) {
                return NO_PARENT;
            }
            boolean unknown = false;
            for (JavaType a : args) {
                if (a instanceof Lambda) {
                    return LAMBDA_ARG;
                }
                unknown |= !a.isKnown();
            }
            return unknown ? UNKNOWN_ARG : AMBIGUOUS;
        }

        ResolvedMethod resolved(Candidate c) {
            TypeInfo owner = db.type(c.info().owner());
            return new ResolvedMethod(c.info().owner(), c.info().name(), c.info().paramTypes(),
                    c.info().returnType(), owner == null ? null : owner.origin(), c.info().isConstructor(),
                    c.info().isStatic(), c.info().isVarargs());
        }

        JavaType creation(JavaParser.CreatorContext c) {
            JavaType type = resolveType(RawType.ofCreatedName(c.createdName()));
            if (c.arrayCreatorRest() != null) {
                walk(c.arrayCreatorRest());
                return withDims(type, RawType.countBrackets(c.arrayCreatorRest()));
            }
            return newObject(c, type, c.classCreatorRest());
        }

        JavaType newObject(ParserRuleContext ctx, JavaType type, JavaParser.ClassCreatorRestContext rest) {
            constructorCall(ctx, type, rest.arguments());
            if (rest.classBody() != null) {
                anonymousBody(rest.classBody(), type);
            }
            return type;
        }

        /** コンストラクタの呼び出しを解決して記録する。this(...) と super(...) にも使う。 */
        JavaType constructorCall(ParserRuleContext ctx, JavaType type, JavaParser.ArgumentsContext argsCtx) {
            List<JavaType> args = argTypes(argsCtx);
            if (!(type instanceof ClassType)) {
                return unresolved(ctx, args, NO_RECEIVER, type);
            }
            ClassType c = (ClassType) type;
            TypeInfo info = db.type(c.fqn());
            if (info == null) {
                record(ctx, null, type, type, NO_TYPE);
                return JavaType.VOID;
            }
            if (info.kind().equals("INTERFACE") || info.kind().equals("ANNOTATION")) {
                record(ctx, null, type, type, null); // インターフェースの無名クラス: コンストラクタはない
                return JavaType.VOID;
            }
            Lookup<List<Candidate>> lookup = members.constructors(c);
            Candidate chosen = lookup.value().isEmpty() ? null
                    : overloads.select(lookup.value(), args, true, c.fqn(), typeVarBounds);
            if (chosen == null) {
                record(ctx, null, type, type,
                        lookup.value().isEmpty() ? NO_METHOD : failureReason(args, true));
            } else {
                record(ctx, resolved(chosen), type, type, null);
            }
            return JavaType.VOID;
        }
    }
}
