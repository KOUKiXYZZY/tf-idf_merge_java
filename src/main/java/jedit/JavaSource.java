package jedit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.ParseTreeWalker;

import jedit.ast.Ast;
import jedit.ast.AstNode;
import jedit.ast.CompilationUnit;
import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;
import jedit.parser.JavaParserBaseListener;

/**
 * Java ソース 1 ファイル。メソッド、フィールド、呼び出しを探して編集し、text() で結果を取り出す。
 * 編集していない部分は、空白・改行・コメントを含めて元の記述のまま出力される。
 */
public final class JavaSource {
    private final String original;
    /** 内部用。ソース全体のトークン列（空白とコメントのトークンを含む）。 */
    public final CommonTokenStream tokens;
    /** 内部用。元のソースの改行コードとインデントの調べ役。 */
    public final Layout layout;
    private final JavaParser.CompilationunitContext tree;
    private final List<MethodEdit> methodEdits = new ArrayList<>();
    private java.util.Map<ParserRuleContext, MethodEdit> methodByContext;
    private final List<CallEdit> callEdits = new ArrayList<>();
    private java.util.Map<ParserRuleContext, CallEdit> callByContext;
    private final List<FieldEdit> fieldEdits = new ArrayList<>();
    private final List<ParserRuleContext> types = new ArrayList<>();
    private final List<Copy> copies = new ArrayList<>();
    private final Map<ParserRuleContext, Set<String>> copiedKeys = new HashMap<>();
    private final Map<ParserRuleContext, Node> nodes = new LinkedHashMap<>();
    private Ast ast;
    Predicate<String> detached = comment -> false;
    private IntUnaryOperator insertionShift = line -> line;

    /** copyInOrder が位置を決めるときに見る、前（または後ろ）のメンバーの数。 */
    private static final int ORDER_CONTEXT = 3;

    /** ほかのソースから写してくるメンバー 1 つ。rename はコンストラクタの名前を直すとき。 */
    @lombok.Value
    private static class Copy {
        ParserRuleContext target;
        boolean field;
        JavaSource from;
        ParserRuleContext context;
        Token rename;
        String newName;
        int anchor;          // 並び順を合わせるときの基準のトークン。合わせないときは -1
        boolean before;      // true なら anchor の前、false なら anchor のある行の後ろ
        boolean anchorField; // 基準のメンバーがフィールドか（間に空行を入れるかどうかに使う）
    }

    private JavaSource(String source) {
        this.original = source;
        Parsed parsed = parseText(source);
        this.tokens = parsed.tokens;
        this.layout = new Layout(source, tokens);
        this.tree = parsed.tree;
        ParseTreeWalker.DEFAULT.walk(new Collector(), parsed.tree);
    }

    /** 文字列を解析する。構文エラーがあれば JavaSyntaxException。 */
    public static JavaSource parse(String source) {
        return new JavaSource(source);
    }

    /** ファイル（UTF-8）を解析する。 */
    public static JavaSource parse(Path file) {
        try {
            return new JavaSource(Compat.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 条件に合うコメントを、宣言の「直前に続くコメント」として扱わないようにする（区切りの印のコメントなど）。
     * copy、declaration()、replaceDeclaration、removeDeclaration の範囲に効く。
     */
    public void detachComments(Predicate<String> isDetached) {
        this.detached = isDetached;
    }

    /**
     * copy で差し込む位置をずらす。「この行の後ろに入れようとしている」行番号を受け取り、
     * 実際に後ろへ入れる行番号（同じか、それより後ろ）を返す関数を渡す。
     */
    public void shiftInsertions(IntUnaryOperator lineToInsertAfter) {
        this.insertionShift = lineToInsertAfter;
    }

    /** パース木の根。型の解決など、編集以外の解析から使う。 */
    public JavaParser.CompilationunitContext tree() {
        return tree;
    }

    /** 内部用。このノードを宣言とするメソッドまたはコンストラクタ。なければ null。 */
    public MethodEdit methodAt(ParserRuleContext context) {
        if (methodByContext == null) {
            methodByContext = new java.util.IdentityHashMap<>();
            for (MethodEdit m : methodEdits) {
                methodByContext.put(m.context(), m);
            }
        }
        return methodByContext.get(context);
    }

    /** 内部用。このノードそのものが表すメソッド呼び出しまたは new による生成。なければ null。 */
    public CallEdit callAt(ParserRuleContext context) {
        if (callByContext == null) {
            callByContext = new java.util.IdentityHashMap<>();
            for (CallEdit c : callEdits) {
                callByContext.put(c.context(), c);
            }
        }
        return callByContext.get(context);
    }

    /** すべてのメソッド宣言（コンストラクタを除く）。 */
    public List<MethodEdit> methods() {
        return filter(methodEdits, m -> !m.isConstructor());
    }

    /** 指定した名前のメソッド宣言。 */
    public List<MethodEdit> methods(String name) {
        return filter(methodEdits, m -> !m.isConstructor() && m.name().equals(name));
    }

    /** すべてのコンストラクタ宣言。 */
    public List<MethodEdit> constructors() {
        return filter(methodEdits, MethodEdit::isConstructor);
    }

    /** 指定したクラスのコンストラクタ宣言。 */
    public List<MethodEdit> constructors(String className) {
        return filter(methodEdits, m -> m.isConstructor() && m.name().equals(className));
    }

    /** 構文木のノードを、探したり書き換えたりできる Node にする。同じノードには常に同じ Node を返す。 */
    public Node node(ParserRuleContext context) {
        Node node = nodes.get(context);
        if (node != null) {
            return node;
        }
        ParserRuleContext root = context;
        while (root.getParent() != null) {
            root = root.getParent();
        }
        if (root != tree) {
            throw new IllegalArgumentException("the node belongs to another source");
        }
        node = new Node(this, context);
        nodes.put(context, node);
        return node;
    }

    /** 指定した種類（JavaParser.StatementContext など）のノードを、ファイル全体から出てくる順に返す。 */
    public List<Node> findAll(Class<? extends ParserRuleContext> kind) {
        return node(tree).findAll(kind);
    }

    /** 指定した種類で、条件に合うノード。 */
    public List<Node> findAll(Class<? extends ParserRuleContext> kind, Predicate<Node> condition) {
        return node(tree).findAll(kind, condition);
    }

    /** ファイル全体を、構文のクラス（MethodCall、If など）の木の根として返す。 */
    public CompilationUnit ast() {
        return astTree().root();
    }

    /** 指定した構文のクラス（Expression.class のような親のクラスも可）のものを、ファイル全体から出てくる順に返す。ast().find(kind) と同じ。 */
    public <T extends AstNode> List<T> find(Class<T> kind) {
        return ast().find(kind);
    }

    /** 指定した構文のクラスで、条件に合うもの。 */
    public <T extends AstNode> List<T> find(Class<T> kind, Predicate<? super T> condition) {
        return ast().find(kind, condition);
    }

    /** 内部用。構文のクラスの木。最初に呼ばれたときに作る。 */
    public Ast astTree() {
        if (ast == null) {
            ast = new Ast(this);
        }
        return ast;
    }

    /** if 文を条件で選ぶ（else if の if も 1 つとして数える）。 */
    public StatementQuery ifs() {
        return new StatementQuery(node(tree), StatementQuery.Kind.IF);
    }

    /** while 文を条件で選ぶ（do-while は含まない）。 */
    public StatementQuery whiles() {
        return new StatementQuery(node(tree), StatementQuery.Kind.WHILE);
    }

    /** for 文を条件で選ぶ（拡張 for 文を含む）。 */
    public StatementQuery fors() {
        return new StatementQuery(node(tree), StatementQuery.Kind.FOR);
    }

    /** すべてのフィールド宣言。 */
    public List<FieldEdit> fields() {
        return Compat.copyOf(fieldEdits);
    }

    /** 指定した名前を宣言しているフィールド宣言。 */
    public List<FieldEdit> fields(String name) {
        return filter(fieldEdits, f -> f.names().contains(name));
    }

    /**
     * ほかのソース（またはこのソース）のメソッドかコンストラクタを、同じ名前のクラスへ写す。
     * 入れ先に同じ名前・同じ仮引数の型のものが既にあれば、何もせず false を返す。import は変更しない。
     */
    public boolean copy(MethodEdit member) {
        return copy(member, sourceClass(member.context()));
    }

    /** 入れ先のクラスを名前で指定して写す。入れ子のクラスは Outer.Inner と書く。 */
    public boolean copy(MethodEdit member, String className) {
        return copy(member, className, false);
    }

    /**
     * copy と同じだが、入れる位置をコピー元での並び順に合わせる。
     * コピー元でそのメンバーより前にあるメンバーのうち、コピー先にもあるものを近い順に 3 つまで見て、そのどれよりも後ろに入れる。
     * 前に 1 つもなければ、後ろにあるメンバーを同じように 3 つまで見て、そのどれよりも前に入れる。
     * どちらもなければ、copy と同じ位置（メソッドはクラスの最後、フィールドは最後のフィールドの後）に入れる。
     */
    public boolean copyInOrder(MethodEdit member) {
        return copy(member, sourceClass(member.context()), true);
    }

    /** コピー先のクラスを名前で指定して、並び順を合わせてコピーする。 */
    public boolean copyInOrder(MethodEdit member, String className) {
        return copy(member, className, true);
    }

    /** フィールド宣言を、並び順を合わせてコピーする。 */
    public boolean copyInOrder(FieldEdit member) {
        return copy(member, sourceClass(member.context()), true);
    }

    /** コピー先のクラスを名前で指定して、フィールド宣言を並び順を合わせてコピーする。 */
    public boolean copyInOrder(FieldEdit member, String className) {
        return copy(member, className, true);
    }

    private boolean copy(MethodEdit member, String className, boolean inOrder) {
        ParserRuleContext target = type(className);
        String key = member.key(false);
        for (MethodEdit m : methodEdits) {
            if (!m.isRemoved() && Declarations.enclosingType(m.context()) == target && m.key(true).equals(key)) {
                return false;
            }
        }
        if (!copiedKeys.computeIfAbsent(target, k -> new HashSet<>()).add(key)) {
            return false;
        }
        String targetName = Declarations.typeName(target);
        boolean rename = member.isConstructor() && !member.name().equals(targetName);
        int[] at = inOrder ? anchorFor(member.source(), member.context(), target) : null;
        copies.add(new Copy(target, false, member.source(), member.context(),
                rename ? member.nameToken() : null, targetName,
                at == null ? -1 : at[0], at != null && at[1] == 1, at != null && at[2] == 1));
        return true;
    }

    /**
     * ほかのソース（またはこのソース）のフィールド宣言を、同じ名前のクラスへ写す。
     * 宣言している名前のどれかが入れ先に既にあれば、何もせず false を返す。import は変更しない。
     */
    public boolean copy(FieldEdit member) {
        return copy(member, sourceClass(member.context()));
    }

    /** 入れ先のクラスを名前で指定して写す。入れ子のクラスは Outer.Inner と書く。 */
    public boolean copy(FieldEdit member, String className) {
        return copy(member, className, false);
    }

    private boolean copy(FieldEdit member, String className, boolean inOrder) {
        ParserRuleContext target = type(className);
        Set<String> keys = copiedKeys.computeIfAbsent(target, k -> new HashSet<>());
        for (String name : member.names()) {
            if (keys.contains("field " + name)) {
                return false;
            }
            for (FieldEdit f : fieldEdits) {
                if (!f.isRemoved() && Declarations.enclosingType(f.context()) == target && f.names().contains(name)) {
                    return false;
                }
            }
        }
        member.names().forEach(name -> keys.add("field " + name));
        int[] at = inOrder ? anchorFor(member.source(), member.context(), target) : null;
        copies.add(new Copy(target, true, member.source(), member.context(), null, null,
                at == null ? -1 : at[0], at != null && at[1] == 1, at != null && at[2] == 1));
        return true;
    }

    /**
     * 並び順を合わせるための基準を探す: { トークンの番号, 前に入れるなら 1, 基準がフィールドなら 1 }。
     * コピー元で前にあるメンバー（近い順）、次に後ろにあるメンバー（近い順）のうち、コピー先にもあるもの。なければ null。
     */
    private int[] anchorFor(JavaSource from, ParserRuleContext context, ParserRuleContext target) {
        ParserRuleContext sourceType = Declarations.enclosingType(context);
        List<Object> members = new ArrayList<>();
        for (MethodEdit m : from.methodEdits) {
            if (Declarations.enclosingType(m.context()) == sourceType) {
                members.add(m);
            }
        }
        for (FieldEdit f : from.fieldEdits) {
            if (Declarations.enclosingType(f.context()) == sourceType) {
                members.add(f);
            }
        }
        members.sort(java.util.Comparator.comparingInt(o -> contextOf(o).getStart().getTokenIndex()));
        int self = -1;
        for (int i = 0; i < members.size(); i++) {
            if (contextOf(members.get(i)) == context) {
                self = i;
            }
        }
        // 前にあるメンバーのうち、コピー先にもあるものを近い順に ORDER_CONTEXT 個まで見て、そのどれよりも後ろに入れる
        int[] best = null;
        int seen = 0;
        for (int i = self - 1; i >= 0 && seen < ORDER_CONTEXT; i--) {
            ParserRuleContext found = sameIn(target, members.get(i));
            if (found == null) {
                continue;
            }
            seen++;
            int stop = Declarations.whole(found).getStop().getTokenIndex();
            if (best == null || stop > best[0]) {
                best = new int[] { stop, 0, members.get(i) instanceof FieldEdit ? 1 : 0 };
            }
        }
        if (best != null) {
            return best;
        }
        // 前に 1 つもなければ、後ろにあるメンバーを同じ数だけ見て、そのどれよりも前に入れる
        for (int i = self + 1; self >= 0 && i < members.size() && seen < ORDER_CONTEXT; i++) {
            ParserRuleContext found = sameIn(target, members.get(i));
            if (found == null) {
                continue;
            }
            seen++;
            int start = Declarations.firstToken(this, found);
            if (best == null || start < best[0]) {
                best = new int[] { start, 1, members.get(i) instanceof FieldEdit ? 1 : 0 };
            }
        }
        return best;
    }

    private static ParserRuleContext contextOf(Object member) {
        return member instanceof MethodEdit ? ((MethodEdit) member).context() : ((FieldEdit) member).context();
    }

    /** コピー元のメンバーと同じもの（メソッドは名前と仮引数の型、フィールドは名前）が、コピー先の型にあればその宣言。 */
    private ParserRuleContext sameIn(ParserRuleContext target, Object member) {
        if (member instanceof MethodEdit) {
            String key = ((MethodEdit) member).key(false);
            for (MethodEdit m : methodEdits) {
                if (!m.isRemoved() && Declarations.enclosingType(m.context()) == target && m.key(true).equals(key)) {
                    return m.context();
                }
            }
            return null;
        }
        for (FieldEdit f : fieldEdits) {
            if (f.isRemoved() || Declarations.enclosingType(f.context()) != target) {
                continue;
            }
            for (String name : ((FieldEdit) member).names()) {
                if (f.names().contains(name)) {
                    return f.context();
                }
            }
        }
        return null;
    }

    private static String sourceClass(ParserRuleContext member) {
        ParserRuleContext type = Declarations.enclosingType(member);
        if (type == null) {
            throw new IllegalArgumentException("a member of an anonymous class needs a class name to copy into");
        }
        return Declarations.path(type);
    }

    private ParserRuleContext type(String className) {
        for (ParserRuleContext t : types) {
            if (Declarations.path(t).equals(className)) {
                return t;
            }
        }
        throw new IllegalArgumentException("no class named " + className + " in the destination");
    }

    /** すべてのメソッド呼び出し（new を除く）。 */
    public List<CallEdit> calls() {
        return filter(callEdits, c -> !c.isCreation());
    }

    /** 指定した名前のメソッド呼び出し。 */
    public List<CallEdit> calls(String name) {
        return filter(callEdits, c -> !c.isCreation() && c.name().equals(name));
    }

    /** すべての new による生成。 */
    public List<CallEdit> creations() {
        return filter(callEdits, CallEdit::isCreation);
    }

    /** 指定したクラスの new による生成。 */
    public List<CallEdit> creations(String className) {
        return filter(callEdits, c -> c.isCreation() && c.name().equals(className));
    }

    /**
     * 記録した編集をすべて適用した結果を返す。編集がなければ入力と同じ文字列。
     * 結果が Java として構文エラーになるなら RewriteException。
     */
    public String text() {
        Rewriter rw = new Rewriter(tokens);
        boolean changed = false;
        for (MethodEdit m : methodEdits) {
            changed |= m.apply(rw);
        }
        for (CallEdit c : callEdits) {
            changed |= c.apply(rw);
        }
        for (FieldEdit f : fieldEdits) {
            changed |= f.apply(rw);
        }
        for (Node n : new ArrayList<>(nodes.values())) {
            if (n.hasEdits() && !insideReplacedNode(n)) {
                n.apply(rw);
                changed = true;
            }
        }
        if (ast != null) {
            changed |= ast.apply(rw);
        }
        Map<ParserRuleContext, List<Copy>> byTarget = new LinkedHashMap<>();
        for (Copy c : copies) {
            byTarget.computeIfAbsent(c.target(), k -> new ArrayList<>()).add(c);
        }
        byTarget.forEach((target, list) -> applyCopies(rw, target, list));
        changed |= !copies.isEmpty();
        if (!changed) {
            return original;
        }
        String result;
        try {
            result = rw.getText();
        } catch (IllegalArgumentException e) {
            throw new RewriteException("conflicting edits: " + e.getMessage(), e);
        }
        try {
            parseText(result);
        } catch (JavaSyntaxException e) {
            throw new RewriteException("rewritten source has a syntax error at " + e.getMessage(), e);
        }
        return result;
    }

    /** 置き換えた（消した）ノードの内側にあるか。内側への編集は捨てる。 */
    private boolean insideReplacedNode(Node node) {
        for (ParserRuleContext p = node.context().getParent(); p != null; p = p.getParent()) {
            Node outer = nodes.get(p);
            if (outer != null && outer.replacesText()) {
                return true;
            }
        }
        return false;
    }

    String originalText() {
        return original;
    }

    /** 1 つの型へ写すメンバーを、フィールド、メソッドの順に差し込む。 */
    private void applyCopies(Rewriter rw, ParserRuleContext type, List<Copy> list) {
        String nl = layout.newline;
        // 本体の { と }、メンバーの並び、メンバーがないときに差し込む場所
        int lbrace = -1;
        int rbrace = type.getStop().getTokenIndex();
        List<ParserRuleContext> members = new ArrayList<>();
        ParserRuleContext body = type;
        if (type instanceof JavaParser.ClassDeclarationContext) {
            JavaParser.ClassDeclarationContext c = (JavaParser.ClassDeclarationContext) type;
            body = c.classBody();
        } else if (type instanceof JavaParser.InterfaceDeclarationContext) {
            JavaParser.InterfaceDeclarationContext c = (JavaParser.InterfaceDeclarationContext) type;
            body = c.interfaceBody();
        } else if (type instanceof JavaParser.RecordDeclarationContext) {
            JavaParser.RecordDeclarationContext c = (JavaParser.RecordDeclarationContext) type;
            body = c.recordBody();
        }
        for (ParseTree child : body.children) {
            if (lbrace < 0 && child instanceof org.antlr.v4.runtime.tree.TerminalNode && ((org.antlr.v4.runtime.tree.TerminalNode) child).getText().equals("{")) {
                lbrace = ((org.antlr.v4.runtime.tree.TerminalNode) child).getSymbol().getTokenIndex();
            } else if (lbrace >= 0 && child instanceof ParserRuleContext
                    && !(((ParserRuleContext) child) instanceof JavaParser.EnumConstantsContext)
                    && !(((ParserRuleContext) child) instanceof JavaParser.EnumBodyDeclarationsContext)) {
                members.add((ParserRuleContext) child);
            }
        }
        int open = lbrace;
        boolean openIsBrace = true;
        if (type instanceof JavaParser.EnumDeclarationContext) {
            JavaParser.EnumDeclarationContext e = (JavaParser.EnumDeclarationContext) type;
            if (e.enumBodyDeclarations() != null) {
                members.addAll(e.enumBodyDeclarations().classBodyDeclaration());
                open = e.enumBodyDeclarations().getStart().getTokenIndex();
                openIsBrace = false;
            } else {
                // 定数だけの enum: 最後の定数の後に ; を補う
                int last = rbrace - 1;
                while (tokens.get(last).getChannel() != Token.DEFAULT_CHANNEL) {
                    last--;
                }
                rw.insertAfter(last, ";");
                open = last;
                openIsBrace = last == lbrace;
            }
        }

        String base = layout.lineIndent(tokens.get(lbrace));
        String indent = null;
        if (!members.isEmpty()) {
            String lead = layout.hiddenBefore(members.get(0).getStart().getTokenIndex());
            if (lead.indexOf('\n') >= 0) {
                indent = lead.substring(lead.lastIndexOf('\n') + 1);
            }
        }
        if (indent == null) {
            indent = base + layout.indentUnit(base);
        }
        String unit = layout.indentUnit(indent);

        int fieldAnchor = open;
        boolean afterField = false;
        for (FieldEdit f : fieldEdits) {
            if (Declarations.enclosingType(f.context()) == type) {
                fieldAnchor = Declarations.whole(f.context()).getStop().getTokenIndex();
                afterField = true;
            }
        }
        int methodAnchor = members.isEmpty() ? open : members.get(members.size() - 1).getStop().getTokenIndex();

        StringBuilder fields = new StringBuilder();
        StringBuilder methods = new StringBuilder();
        // 並び順を合わせるもの: 基準ごとにまとめ、コピー元での順に並べて入れる
        Map<Long, List<Copy>> placed = new LinkedHashMap<>();
        for (Copy c : list) {
            if (c.anchor() >= 0) {
                placed.computeIfAbsent(c.anchor() * 2L + (c.before() ? 1 : 0), k -> new ArrayList<>()).add(c);
            }
        }
        for (List<Copy> group : placed.values()) {
            group.sort(java.util.Comparator.comparingInt(c -> c.context().getStart().getTokenIndex()));
            Copy first = group.get(0);
            StringBuilder text = new StringBuilder();
            if (first.before()) {
                for (int i = 0; i < group.size(); i++) {
                    Copy c = group.get(i);
                    boolean nextField = i + 1 < group.size() ? group.get(i + 1).field() : first.anchorField();
                    text.append(Declarations.snippet(c.from(), c.context(), c.rename(), c.newName(), indent, unit, nl))
                            .append(c.field() && nextField ? nl : nl + nl).append(indent);
                }
                rw.insertBefore(first.anchor(), text.toString());
                continue;
            }
            boolean previousField = first.anchorField();
            for (Copy c : group) {
                text.append(c.field() && previousField ? nl : nl + nl).append(indent)
                        .append(Declarations.snippet(c.from(), c.context(), c.rename(), c.newName(), indent, unit, nl));
                previousField = c.field();
            }
            if (first.anchor() == methodAnchor) {
                methods.append(text); // 同じ場所に入る普通のコピーより前に置く
            } else if (first.anchor() == fieldAnchor) {
                fields.append(text);
            } else {
                insertAfterLine(rw, first.anchor(), text.toString(), rbrace, base, indent, false);
            }
        }
        for (Copy c : list) {
            if (c.anchor() >= 0) {
                continue;
            }
            String code = Declarations.snippet(c.from(), c.context(), c.rename(), c.newName(), indent, unit, nl);
            if (c.field()) {
                if (fields.length() == 0 && !afterField && !openIsBrace) {
                    fields.append(nl);
                }
                fields.append(nl).append(indent).append(code);
            } else {
                methods.append(nl).append(nl).append(indent).append(code);
            }
        }
        if (methodAnchor == open && openIsBrace && fields.length() == 0 && methods.length() > 0) {
            methods.delete(0, nl.length()); // { の直後に入る最初のメソッドの前は、あけない
        }
        if (fieldAnchor == methodAnchor) {
            insertAfterLine(rw, fieldAnchor, fields.append(methods).toString(), rbrace, base, indent, false);
        } else {
            // フィールドを { の直後に入れるときは、続くメンバーとの間を 1 行あける
            insertAfterLine(rw, fieldAnchor, fields.toString(), rbrace, base, indent, !afterField);
            insertAfterLine(rw, methodAnchor, methods.toString(), rbrace, base, indent, false);
        }
    }

    /** anchor のトークンがある行の終わり（行末コメントの後）に text を差し込む。 */
    private void insertAfterLine(Rewriter rw, int anchor, String text, int rbrace, String base, String indent,
                                 boolean blankAfter) {
        if (text.isEmpty()) {
            return;
        }
        String nl = layout.newline;
        int p = anchor + 1;
        boolean onlySpace = true;
        while (tokens.get(p).getChannel() != Token.DEFAULT_CHANNEL) {
            Token t = tokens.get(p);
            if (t.getType() == JavaLexer.WS && t.getText().indexOf('\n') >= 0) {
                int wanted = insertionShift.applyAsInt(t.getLine());
                for (int i = p + 1; wanted > t.getLine() && tokens.get(i).getType() != Token.EOF
                        && tokens.get(i).getLine() <= wanted; i++) {
                    Token later = tokens.get(i);
                    if (later.getType() == JavaLexer.WS && later.getText().indexOf('\n') >= 0
                            && later.getLine() == wanted) {
                        p = i;
                        t = later;
                    }
                }
                boolean alreadyBlank = Declarations.count(t.getText(), '\n') > 1;
                rw.insertBefore(p, blankAfter && !alreadyBlank ? text + nl : text);
                return;
            }
            onlySpace &= t.getType() == JavaLexer.WS;
            p++;
        }
        // 同じ行に次のトークンが続いている: それを新しい行へ送る
        if (onlySpace && p > anchor + 1) {
            rw.delete(anchor + 1, p - 1);
        }
        rw.insertBefore(p, text + nl + (p == rbrace ? base : indent));
    }

    static String enclosingClassName(ParserRuleContext context) {
        for (ParserRuleContext p = context.getParent(); p != null; p = p.getParent()) {
            if (p instanceof JavaParser.ClassDeclarationContext) {
                JavaParser.ClassDeclarationContext c = (JavaParser.ClassDeclarationContext) p;
                return c.identifier().getText();
            }
            if (p instanceof JavaParser.InterfaceDeclarationContext) {
                JavaParser.InterfaceDeclarationContext c = (JavaParser.InterfaceDeclarationContext) p;
                return c.identifier().getText();
            }
            if (p instanceof JavaParser.EnumDeclarationContext) {
                JavaParser.EnumDeclarationContext c = (JavaParser.EnumDeclarationContext) p;
                return c.identifier().getText();
            }
            if (p instanceof JavaParser.RecordDeclarationContext) {
                JavaParser.RecordDeclarationContext c = (JavaParser.RecordDeclarationContext) p;
                return c.identifier().getText();
            }
        }
        return "";
    }

    private static <T> List<T> filter(List<T> list, Predicate<T> predicate) {
        List<T> result = new ArrayList<>();
        for (T item : list) {
            if (predicate.test(item)) {
                result.add(item);
            }
        }
        return result;
    }

    @lombok.Value
    private static class Parsed {
        CommonTokenStream tokens;
        JavaParser.CompilationunitContext tree;
    }

    private static Parsed parseText(String source) {
        BaseErrorListener throwing = new BaseErrorListener() {
            @Override
            public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol, int line,
                                    int charPositionInLine, String msg, RecognitionException e) {
                throw new JavaSyntaxException(line + ":" + (charPositionInLine + 1) + " " + msg);
            }
        };
        JavaLexer lexer = new JavaLexer(CharStreams.fromString(source));
        lexer.removeErrorListeners();
        lexer.addErrorListener(throwing);
        CommonTokenStream tokens = new CommonTokenStream(lexer);
        JavaParser parser = new JavaParser(tokens);
        parser.removeErrorListeners();
        parser.addErrorListener(throwing);
        return new Parsed(tokens, parser.compilationunit());
    }

    /** パース木を 1 回たどって、編集対象を集める。同じ対象には常に同じオブジェクトを返すため。 */
    private final class Collector extends JavaParserBaseListener {
        @Override
        public void enterMethodDeclaration(JavaParser.MethodDeclarationContext ctx) {
            methodEdits.add(new MethodEdit(JavaSource.this, ctx, ctx.identifier().getStart(), false,
                    ctx.formalParameters(), ctx.methodBody().block()));
        }

        @Override
        public void enterInterfaceCommonBodyDeclaration(JavaParser.InterfaceCommonBodyDeclarationContext ctx) {
            methodEdits.add(new MethodEdit(JavaSource.this, ctx, ctx.identifier().getStart(), false,
                    ctx.formalParameters(), ctx.methodBody().block()));
        }

        @Override
        public void enterConstructorDeclaration(JavaParser.ConstructorDeclarationContext ctx) {
            methodEdits.add(new MethodEdit(JavaSource.this, ctx, ctx.identifier().getStart(), true,
                    ctx.formalParameters(), ctx.block()));
        }

        @Override
        public void enterFieldDeclaration(JavaParser.FieldDeclarationContext ctx) {
            fieldEdits.add(new FieldEdit(JavaSource.this, ctx));
        }

        @Override
        public void enterConstDeclaration(JavaParser.ConstDeclarationContext ctx) {
            fieldEdits.add(new FieldEdit(JavaSource.this, ctx));
        }

        @Override
        public void enterClassDeclaration(JavaParser.ClassDeclarationContext ctx) {
            types.add(ctx);
        }

        @Override
        public void enterInterfaceDeclaration(JavaParser.InterfaceDeclarationContext ctx) {
            types.add(ctx);
        }

        @Override
        public void enterEnumDeclaration(JavaParser.EnumDeclarationContext ctx) {
            types.add(ctx);
        }

        @Override
        public void enterRecordDeclaration(JavaParser.RecordDeclarationContext ctx) {
            types.add(ctx);
        }

        @Override
        public void enterMethodCall(JavaParser.MethodCallContext ctx) {
            Token nameToken = ctx.identifier() == null ? null : ctx.identifier().getStart();
            String name = ctx.identifier() != null ? ctx.identifier().getText()
                    : ctx.THIS() != null ? "this" : "super";
            callEdits.add(new CallEdit(JavaSource.this, ctx, nameToken, name, false, ctx.arguments()));
        }

        @Override
        public void enterSuperSuffix(JavaParser.SuperSuffixContext ctx) {
            if (ctx.identifier() != null && ctx.arguments() != null) {
                callEdits.add(new CallEdit(JavaSource.this, ctx, ctx.identifier().getStart(),
                        ctx.identifier().getText(), false, ctx.arguments()));
            }
        }

        @Override
        public void enterExplicitGenericInvocationSuffix(JavaParser.ExplicitGenericInvocationSuffixContext ctx) {
            if (ctx.identifier() != null) {
                callEdits.add(new CallEdit(JavaSource.this, ctx, ctx.identifier().getStart(),
                        ctx.identifier().getText(), false, ctx.arguments()));
            }
        }

        @Override
        public void enterCreator(JavaParser.CreatorContext ctx) {
            if (ctx.classCreatorRest() == null || ctx.createdName().identifier().isEmpty()) {
                return;
            }
            List<JavaParser.IdentifierContext> ids = ctx.createdName().identifier();
            callEdits.add(new CallEdit(JavaSource.this, ctx, null, ids.get(ids.size() - 1).getText(),
                    true, ctx.classCreatorRest().arguments()));
        }

        @Override
        public void enterInnerCreator(JavaParser.InnerCreatorContext ctx) {
            callEdits.add(new CallEdit(JavaSource.this, ctx, null, ctx.identifier().getText(),
                    true, ctx.classCreatorRest().arguments()));
        }
    }
}
