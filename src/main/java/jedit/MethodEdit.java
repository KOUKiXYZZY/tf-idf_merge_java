package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;

/** メソッド宣言、またはコンストラクタ宣言 1 つへの編集。 */
public final class MethodEdit {
    private final JavaSource source;
    private final ParserRuleContext context;
    private final Token nameToken;
    private final boolean constructor;
    private final JavaParser.BlockContext body; // 本体がなければ null
    private final CommaList parameters;
    private final String parameterKey;

    private String newName;
    private String newBody;
    private boolean removed;
    private String declarationCode;
    private boolean declarationRemoved;
    private final List<String> startStatements = new ArrayList<>();
    private final List<String> endStatements = new ArrayList<>();

    MethodEdit(JavaSource source, ParserRuleContext context, Token nameToken, boolean constructor,
               JavaParser.FormalParametersContext formalParameters, JavaParser.BlockContext body) {
        this.source = source;
        this.context = context;
        this.nameToken = nameToken;
        this.constructor = constructor;
        this.body = body;

        List<ParserRuleContext> params = new ArrayList<>();
        for (ParseTree child : formalParameters.children) {
            if (child instanceof JavaParser.ReceiverParameterContext
                    || child instanceof JavaParser.FormalParameterContext) {
                params.add((ParserRuleContext) child);
            } else if (child instanceof JavaParser.FormalParameterListContext) {
                params.addAll(((JavaParser.FormalParameterListContext) child).formalParameter());
            }
        }
        this.parameters = new CommaList(source.tokens, formalParameters.getStart().getTokenIndex(), params);

        List<String> types = new ArrayList<>();
        for (ParserRuleContext p : params) {
            if (p instanceof JavaParser.FormalParameterContext) {
                JavaParser.FormalParameterContext f = (JavaParser.FormalParameterContext) p;
                StringBuilder type = new StringBuilder(f.typeType().getText());
                for (ParseTree child : f.children) {
                    if (child.getText().equals("...")) {
                        type.append("...");
                    }
                }
                for (ParseTree child : f.variableDeclaratorId().children) {
                    if (child.getText().equals("[")) {
                        type.append("[]");
                    }
                }
                types.add(type.toString());
            }
        }
        this.parameterKey = String.join(",", types);
    }

    /** メソッド名。コンストラクタの場合はクラス名。 */
    public String name() {
        return nameToken.getText();
    }

    public boolean isConstructor() {
        return constructor;
    }

    /**
     * 宣言に書かれた戻り値の型（void、int、List&lt;String&gt; など。書かれたままで、完全修飾名にはしない）。
     * コンストラクタなら null。
     */
    public String returnType() {
        if (constructor || context.children == null) {
            return null;
        }
        String type = null;
        StringBuilder dims = new StringBuilder();
        for (ParseTree child : context.children) {
            if (child instanceof JavaParser.TypeTypeOrVoidContext) {
                JavaParser.TypeTypeOrVoidContext t = (JavaParser.TypeTypeOrVoidContext) child;
                type = source.tokens.getText(t);
            } else if (type != null && child.getText().equals("[")) {
                dims.append("[]"); // int[] f()[] のように、仮引数の後ろに書かれた配列の印
            }
        }
        return type == null ? null : type + dims;
    }

    /** 書き換え前の仮引数の個数。 */
    public int parameterCount() {
        return parameters.size();
    }

    /** 本体（{ ... }）があれば true。抽象メソッドなどは false。 */
    public boolean hasBody() {
        return body != null;
    }

    /** このメソッドを囲んでいるクラス（インターフェース、enum、record）の名前。 */
    public String enclosingClassName() {
        return JavaSource.enclosingClassName(context);
    }

    /** 元の記述（戻り値の型から本体の終わりまで。修飾子は含まない）。 */
    public String text() {
        return source.tokens.getText(context);
    }

    /** この編集対象に対応するパース木のノード。型の解決などから使う。 */
    public ParserRuleContext context() {
        return context;
    }

    /** このメソッド宣言のノード。中を探したり、文を書き換えたりするときに使う。 */
    public Node node() {
        return source.node(context);
    }

    /** このメソッドの中から、指定した種類のノードを探す。 */
    public List<Node> findAll(Class<? extends ParserRuleContext> kind) {
        return node().findAll(kind);
    }

    /** このメソッドの中から、指定した種類で条件に合うノードを探す。 */
    public List<Node> findAll(Class<? extends ParserRuleContext> kind, java.util.function.Predicate<Node> condition) {
        return node().findAll(kind, condition);
    }

    /** このメソッドの中の if 文を条件で選ぶ。 */
    public StatementQuery ifs() {
        return node().ifs();
    }

    /** このメソッドの中の while 文を条件で選ぶ（do-while は含まない）。 */
    public StatementQuery whiles() {
        return node().whiles();
    }

    /** このメソッドの中の for 文を条件で選ぶ（拡張 このメソッドの中の for 文を含む）。 */
    public StatementQuery fors() {
        return node().fors();
    }

    /** 本体の文（入れ子のブロックの中も含む）。 */
    public List<Node> statements() {
        return node().statements();
    }

    /** 元の記述の行番号（1 始まり）。 */
    public int line() {
        return context.getStart().getLine();
    }

    public MethodEdit rename(String newName) {
        if (constructor) {
            throw new UnsupportedOperationException("cannot rename a constructor");
        }
        this.newName = newName;
        return this;
    }

    /** 書き換え前の index 番目の前に仮引数を追加する（index == parameterCount() なら末尾）。 */
    public MethodEdit addParameter(int index, String code) {
        parameters.add(index, code);
        return this;
    }

    /** 末尾に仮引数を追加する。 */
    public MethodEdit addParameter(String code) {
        return addParameter(parameters.size(), code);
    }

    /** 書き換え前の index 番目の仮引数を削除する。 */
    public MethodEdit removeParameter(int index) {
        parameters.remove(index);
        return this;
    }

    /** 本体の先頭に文を追加する。 */
    public MethodEdit insertAtStart(String statement) {
        requireBodyForInsert();
        startStatements.add(statement);
        return this;
    }

    /** 本体の末尾に文を追加する。 */
    public MethodEdit insertAtEnd(String statement) {
        requireBodyForInsert();
        endStatements.add(statement);
        return this;
    }

    /** 本体（{ から } まで）を置き換える。 */
    public MethodEdit replaceBody(String block) {
        if (body == null) {
            throw new IllegalStateException("method has no body: " + name());
        }
        if (!startStatements.isEmpty() || !endStatements.isEmpty()) {
            throw new IllegalStateException("replaceBody cannot be combined with insertAtStart/insertAtEnd");
        }
        this.newBody = block;
        return this;
    }

    /** このメソッドを、直前の Javadoc ごと削除する。 */
    public void remove() {
        removed = true;
    }

    /** 宣言 1 つ分の範囲（直前に続くコメントから末尾まで）の記述と場所。 */
    public Declaration declaration() {
        return Declarations.describe(source, context);
    }

    /** 囲んでいるクラスの、外側からの名前の並び（Outer.Inner）。無名クラス・ローカルクラスのメンバーなら null。 */
    public String classPath() {
        return Declarations.memberPath(context);
    }

    /**
     * 宣言 1 つ分の範囲を code に置き換える。code は declaration().text() と同じ形
     * （1 行目は行頭から、2 行目以降は 1 行目からの字下げ）で渡す。この宣言へのほかの編集は捨てられる。
     */
    public void replaceDeclaration(String code) {
        this.declarationCode = code;
    }

    /** 宣言 1 つ分の範囲ちょうどを消す。remove() と違い、空行で離れた上のコメントは残す。 */
    public void removeDeclaration() {
        this.declarationRemoved = true;
    }

    private boolean applyDeclaration(Rewriter rw) {
        if (declarationRemoved) {
            Declarations.removeExact(source, rw, context);
        } else if (declarationCode != null) {
            Declarations.replace(source, rw, context, declarationCode);
        }
        return declarationRemoved || declarationCode != null;
    }

    /** 同じメソッドかどうかを見分ける文字列: 名前と仮引数の型の並び（calc(int,String)）。コンストラクタは <init>(int)。 */
    public String signature() {
        return key(false);
    }

    JavaSource source() {
        return source;
    }

    Token nameToken() {
        return nameToken;
    }

    boolean isRemoved() {
        return removed;
    }

    /**
     * 同じメソッドかどうかを比べるための文字列: 名前と、書かれたままの仮引数の型の並び。
     * renamed が true なら、rename で付けた新しい名前を使う。
     */
    String key(boolean renamed) {
        String name = constructor ? "<init>" : renamed && newName != null ? newName : name();
        return name + "(" + parameterKey + ")";
    }

    private void requireBodyForInsert() {
        if (body == null) {
            throw new IllegalStateException("method has no body: " + name());
        }
        if (newBody != null) {
            throw new IllegalStateException("insertAtStart/insertAtEnd cannot be combined with replaceBody");
        }
    }

    boolean apply(Rewriter rw) {
        if (applyDeclaration(rw)) {
            return true;
        }
        if (removed) {
            Declarations.remove(source, rw, context);
            return true;
        }
        boolean changed = false;
        if (newName != null) {
            rw.replace(nameToken, newName);
            changed = true;
        }
        changed |= parameters.apply(rw);
        if (newBody != null) {
            rw.replace(body.getStart(), body.getStop(), newBody);
            changed = true;
        }
        if (!startStatements.isEmpty() || !endStatements.isEmpty()) {
            applyInserts(rw);
            changed = true;
        }
        return changed;
    }

    private void applyInserts(Rewriter rw) {
        Layout layout = source.layout;
        String nl = layout.newline;
        int lbrace = body.getStart().getTokenIndex();
        int rbrace = body.getStop().getTokenIndex();
        List<JavaParser.BlockStatementContext> statements = body.blockStatement();

        if (statements.isEmpty()) {
            String base = layout.lineIndent(body.getStart());
            String indent = base + layout.indentUnit(base);
            StringBuilder sb = new StringBuilder();
            for (String s : startStatements) {
                sb.append(nl).append(indent).append(layout.reindent(s, indent));
            }
            for (String s : endStatements) {
                sb.append(nl).append(indent).append(layout.reindent(s, indent));
            }
            String inner = layout.hiddenBefore(rbrace);
            if (inner.indexOf('\n') < 0) {
                // { と } が同じ行にある: } を新しい行に置く
                sb.append(nl).append(base);
                if (Compat.isBlank(inner) && rbrace > lbrace + 1) {
                    rw.delete(lbrace + 1, rbrace - 1);
                }
            }
            rw.insertAfter(lbrace, sb.toString());
            return;
        }

        if (!startStatements.isEmpty()) {
            Token first = statements.get(0).getStart();
            String lead = layout.hiddenBefore(first.getTokenIndex());
            StringBuilder sb = new StringBuilder();
            if (lead.indexOf('\n') >= 0) {
                String indent = lead.substring(lead.lastIndexOf('\n') + 1);
                for (String s : startStatements) {
                    sb.append(layout.reindent(s, indent)).append(nl).append(indent);
                }
            } else {
                for (String s : startStatements) {
                    sb.append(Compat.strip(s)).append(' ');
                }
            }
            rw.insertBefore(first, sb.toString());
        }

        if (!endStatements.isEmpty()) {
            Token lastStart = statements.get(statements.size() - 1).getStart();
            Token lastStop = statements.get(statements.size() - 1).getStop();
            Token beforeBrace = source.tokens.get(rbrace - 1);
            boolean braceOnOwnLine = beforeBrace.getType() == JavaLexer.WS
                    && beforeBrace.getText().indexOf('\n') >= 0;
            StringBuilder sb = new StringBuilder();
            if (braceOnOwnLine) {
                String lead = layout.hiddenBefore(lastStart.getTokenIndex());
                String indent = lead.indexOf('\n') >= 0
                        ? lead.substring(lead.lastIndexOf('\n') + 1)
                        : layout.lineIndent(lastStart);
                for (String s : endStatements) {
                    sb.append(nl).append(indent).append(layout.reindent(s, indent));
                }
                // 最後の文の行末コメントの後ろ、} の行の直前に入れる
                rw.insertBefore(rbrace - 1, sb.toString());
            } else {
                for (String s : endStatements) {
                    sb.append(' ').append(Compat.strip(s));
                }
                rw.insertAfter(lastStop, sb.toString());
            }
        }
    }
}
