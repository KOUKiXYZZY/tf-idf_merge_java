package jedit.ast.decl;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.Compat;
import jedit.Declarations;
import jedit.FieldEdit;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.Rewriter;
import jedit.ast.Annotation;
import jedit.ast.AstNode;
import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;

/**
 * 修飾子を持つ宣言（型、メソッド、コンストラクタ、フィールド、初期化子、{@code @interface} の要素）の親。
 * 指すノードは修飾子とアノテーションを含む外側のノード。修飾子は、指すノードから宣言そのもののノードまでの間に
 * 書かれたものをすべて拾う（インターフェースのメソッドでは、2 つの階層に分かれて書かれる）。
 */
public abstract class Decl extends AstNode {
    /** 既存の編集対象（MethodEdit / FieldEdit）がなく、自分で消すと記録したか。apply で流す。 */
    private boolean removedHere;
    /** 宣言の前に入れる記述。apply で流す。 */
    private final List<String> before = new ArrayList<>();

    Decl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /**
     * この宣言を、修飾子と直前の Javadoc ごと消す（MethodEdit.remove / FieldEdit.remove と同じ消し方）。
     * メソッド、コンストラクタ、フィールドは edit() に回す。edit() のないもの（型の宣言、初期化子、record の短いコンストラクタ、
     * {@code @interface} の中の定数）は自分で記録する。ファイルの先頭の宣言（前に何もない）は、Javadoc と直後の空白ごと消す。
     * replace と両方呼ばれたら remove が優先する。{@code @interface} の要素（AnnotationMember）は UnsupportedOperationException。
     */
    @Override
    public void remove() {
        if (this instanceof AnnotationMember) {
            throw unsupported("remove");
        }
        markRemoved();
        MethodEdit method = this instanceof MethodDecl ? ((MethodDecl) this).edit()
                : this instanceof ConstructorDecl ? ((ConstructorDecl) this).edit() : null;
        FieldEdit field = this instanceof FieldDecl ? ((FieldDecl) this).edit() : null;
        if (method != null) {
            method.remove();
        } else if (field != null) {
            field.remove();
        } else {
            removedHere = true;
        }
    }

    /**
     * この宣言の前に、同じインデントの新しい行として入れる。宣言の直前に続くコメント（Javadoc など）があれば、その前に入れる
     * （境目は MethodEdit.declaration() と同じ決め方。空行で離れたコメントと、detachComments で切り離したコメントは含めない）。
     * 宣言が行の途中から始まるなら、同じ行に入れる。
     * remove() と両方呼ばれたら（順は問わない）、入れた記述が消した宣言の場所（その前の空行とインデント）に残る。
     */
    @Override
    public AstNode insertBefore(String code) {
        before.add(code);
        return this;
    }

    /** この宣言の後ろに入れる（Node.insertAfter と同じ決まり。行末のコメントの後ろ、次の行の前）。 */
    @Override
    public AstNode insertAfter(String code) {
        node().insertAfter(code);
        return this;
    }

    @Override
    protected boolean apply(Rewriter rw) {
        if (before.isEmpty() && !removedHere) {
            return false;
        }
        int first = Declarations.firstTokenOf(source, context);
        int from = first == 0 || !(removedHere || removedByEdit()) ? first : Declarations.removalStart(source, context);
        if (!before.isEmpty() && from < first) {
            // 消す宣言の前に入れる: 消す範囲（直前の改行を含む空白から）の先頭に入れると残る。
            // 消える空白（空行とインデント）を前に付けて、宣言のあった所に置く
            String indent = source.layout.lineIndent(source.tokens.get(first));
            StringBuilder sb = new StringBuilder(source.tokens.get(from).getText());
            for (int i = 0; i < before.size(); i++) {
                if (i > 0) {
                    sb.append(source.layout.newline).append(indent);
                }
                sb.append(node().fit(before.get(i), indent));
            }
            rw.insertBefore(from, sb.toString());
        } else if (!before.isEmpty()) {
            // Node.apply の前への挿入と同じ書式。ファイルの最初のトークンは行の先頭として扱う
            Token token = source.tokens.get(first);
            String indent = source.layout.lineIndent(token);
            Token previous = first > 0 ? source.tokens.get(first - 1) : null;
            boolean startsLine = previous == null || (previous.getType() == JavaLexer.WS
                    && (previous.getText().indexOf('\n') >= 0 || first == 1));
            for (String code : before) {
                rw.insertBefore(first, startsLine ? node().fit(code, indent) + source.layout.newline + indent
                        : Compat.strip(code) + " ");
            }
        }
        if (removedHere) {
            if (first == 0) {
                // ファイルの先頭の宣言: removeRange では Javadoc だけが残るので、先頭から消し、直後の空白も消す。
                // 空白は別の削除にする（次の宣言も消すとき、その範囲と部分的に重ならないように）
                int stop = context.getStop().getTokenIndex();
                rw.delete(0, stop);
                if (source.tokens.get(stop + 1).getType() == JavaLexer.WS) {
                    rw.delete(stop + 1, stop + 1);
                }
            } else {
                // Declarations.whole は使わない（ローカルの型や @interface の中の型では、外側のメンバーまで広がる）
                Declarations.removeRange(source, rw, context);
            }
        }
        return true;
    }

    /** edit()（MethodEdit / FieldEdit）で消すと記録されているか。Decl.remove() からでも、edit() を直接使っても。 */
    private boolean removedByEdit() {
        if (this instanceof MethodDecl || this instanceof ConstructorDecl) {
            MethodEdit method = this instanceof MethodDecl ? ((MethodDecl) this).edit() : ((ConstructorDecl) this).edit();
            return method != null && method.isRemoved();
        }
        if (this instanceof FieldDecl) {
            FieldEdit field = ((FieldDecl) this).edit();
            return field != null && field.isRemoved();
        }
        return false;
    }

    /** 修飾子のキーワード（{@code public}、{@code static}、インターフェースの {@code default} など）を書かれた順に。アノテーションは含まない。 */
    public List<String> modifiers() {
        List<String> result = new ArrayList<>();
        for (ParseTree m : AstDeclarations.modifiers(context)) {
            if (AstDeclarations.annotationOf(m) == null) {
                result.add(m.getText());
            }
        }
        return result;
    }

    /** 修飾子として書かれたアノテーションを、書かれた順に。 */
    public List<Annotation> annotations() {
        List<JavaParser.AnnotationContext> annotations = new ArrayList<>();
        for (ParseTree m : AstDeclarations.modifiers(context)) {
            JavaParser.AnnotationContext a = AstDeclarations.annotationOf(m);
            if (a != null) {
                annotations.add(a);
            }
        }
        return parts(annotations, Annotation.class);
    }

    /** 修飾子のキーワード keyword（{@code "final"} など）が書かれているか。 */
    public boolean hasModifier(String keyword) {
        return modifiers().contains(keyword);
    }

    /** {@code public} が書かれているか。 */
    public boolean isPublic() {
        return hasModifier("public");
    }

    /** {@code protected} が書かれているか。 */
    public boolean isProtected() {
        return hasModifier("protected");
    }

    /** {@code private} が書かれているか。 */
    public boolean isPrivate() {
        return hasModifier("private");
    }

    /** {@code static} が書かれているか（初期化子の {@code static { }} を含む）。 */
    public boolean isStatic() {
        return hasModifier("static");
    }

    /** {@code abstract} が書かれているか。 */
    public boolean isAbstract() {
        return hasModifier("abstract");
    }

    /** {@code final} が書かれているか。 */
    public boolean isFinal() {
        return hasModifier("final");
    }

    /** 宣言そのもののノード（classDeclaration、methodDeclaration など）。 */
    final ParserRuleContext declarationNode() {
        return AstDeclarations.declaration(context);
    }
}
