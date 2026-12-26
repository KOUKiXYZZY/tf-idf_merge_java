package jedit.ast;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;

import jedit.JavaSource;
import jedit.Rewriter;
import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;

/** import の宣言（{@code import a.B;}、{@code import static a.B.*;}）。 */
public final class ImportDecl extends AstNode {
    /** ファイルの最初の行の import として、自分で消すと記録したか。apply で流す。 */
    private boolean removedFirstLine;

    ImportDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /**
     * この import を消す（Node.remove と同じ決まり。行にほかに何もなければ行ごと）。
     * ファイルの最初のトークンで、行にほかに何もなければ、その行の改行までを消す（Node.remove では先頭に空行が残るため）。
     */
    @Override
    public void remove() {
        if (context.getStart().getTokenIndex() == 0 && ushiroNiNaniMoNai()) {
            markRemoved();
            removedFirstLine = true;
        } else {
            node().remove();
        }
    }

    /** この import の前に入れる（Node.insertBefore）。 */
    @Override
    public AstNode insertBefore(String code) {
        node().insertBefore(code);
        return this;
    }

    /** この import の後ろに入れる（Node.insertAfter）。 */
    @Override
    public AstNode insertAfter(String code) {
        node().insertAfter(code);
        return this;
    }

    /** 後ろの同じ行に何もないか（直後がファイルの終わりか、改行を含む空白）。 */
    private boolean ushiroNiNaniMoNai() {
        Token following = source.tokens.get(context.getStop().getTokenIndex() + 1);
        return following.getType() == Token.EOF
                || (following.getType() == JavaLexer.WS && following.getText().indexOf('\n') >= 0);
    }

    @Override
    protected boolean apply(Rewriter rw) {
        if (!removedFirstLine) {
            return false;
        }
        int stop = context.getStop().getTokenIndex();
        rw.delete(0, stop);
        Token following = source.tokens.get(stop + 1);
        if (following.getType() == JavaLexer.WS) {
            // 空白のうち、最初の改行までを消す（その後ろの空行とインデントは残す）
            String space = following.getText();
            rw.replace(stop + 1, stop + 1, space.substring(space.indexOf('\n') + 1));
        }
        return true;
    }

    /** import する名前。{@code .*} は含まない（{@code import static a.B.*;} なら {@code a.B}）。 */
    public String name() {
        return declaration().qualifiedName().getText();
    }

    /** {@code import static} か。 */
    public boolean isStatic() {
        return declaration().STATIC() != null;
    }

    /** {@code .*} の付いた形か。 */
    public boolean isOnDemand() {
        return declaration().MUL() != null;
    }

    private JavaParser.ImportDeclarationContext declaration() {
        return (JavaParser.ImportDeclarationContext) context;
    }
}
