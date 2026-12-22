package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.ast.decl.FieldDecl;
import jedit.parser.JavaParser;

/** フィールド宣言 1 つ。「int a, b;」のように複数の名前をまとめた宣言も 1 つとして扱う。 */
public final class FieldEdit {
    private final JavaSource source;
    private final ParserRuleContext context;
    private final List<String> names = new ArrayList<>();
    private boolean removed;
    private String declarationCode;
    private boolean declarationRemoved;

    FieldEdit(JavaSource source, JavaParser.FieldDeclarationContext context) {
        this.source = source;
        this.context = context;
        for (JavaParser.VariableDeclaratorContext d : context.variableDeclarators().variableDeclarator()) {
            names.add(d.variableDeclaratorId().identifier().getText());
        }
    }

    /** インターフェースの定数。 */
    FieldEdit(JavaSource source, JavaParser.ConstDeclarationContext context) {
        this.source = source;
        this.context = context;
        for (JavaParser.ConstantDeclaratorContext d : context.constantDeclarator()) {
            names.add(d.identifier().getText());
        }
    }

    /** この宣言が宣言している名前。 */
    public List<String> names() {
        return Compat.copyOf(names);
    }

    /** このフィールドを囲んでいるクラス（インターフェース、enum、record）の名前。 */
    public String enclosingClassName() {
        return JavaSource.enclosingClassName(context);
    }

    /** 元の記述（型から ; まで。修飾子は含まない）。 */
    public String text() {
        return source.tokens.getText(context);
    }

    /** この編集対象に対応するパース木のノード。 */
    public ParserRuleContext context() {
        return context;
    }

    /** この宣言のノード。中を探したり、文を書き換えたりするときに使う。 */
    public Node node() {
        return source.node(context);
    }

    /** この宣言の構文のクラス。 */
    public FieldDecl ast() {
        return (FieldDecl) source.astTree().enclosing(context);
    }

    /** 元の記述の行番号（1 始まり）。 */
    public int line() {
        return context.getStart().getLine();
    }

    /** この宣言を、直前の Javadoc ごと削除する。 */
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

    JavaSource source() {
        return source;
    }

    /** 内部用。remove() で消すと記録されたか。 */
    public boolean isRemoved() {
        return removed;
    }

    boolean apply(Rewriter rw) {
        if (applyDeclaration(rw)) {
            return true;
        }
        if (removed) {
            Declarations.remove(source, rw, context);
        }
        return removed;
    }
}
