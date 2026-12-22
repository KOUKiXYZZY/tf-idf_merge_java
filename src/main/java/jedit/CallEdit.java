package jedit;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;

import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/** メソッド呼び出し、または new による生成 1 か所への編集。 */
public final class CallEdit {
    private final JavaSource source;
    private final ParserRuleContext context;
    private final Token nameToken; // this(...) / super(...) と new では null
    private final String name;
    private final boolean creation;
    private final CommaList arguments;
    private final List<JavaParser.ExpressionContext> expressions;
    private String newName;

    CallEdit(JavaSource source, ParserRuleContext context, Token nameToken, String name,
             boolean creation, JavaParser.ArgumentsContext args) {
        this.source = source;
        this.context = context;
        this.nameToken = nameToken;
        this.name = name;
        this.creation = creation;
        this.expressions = args.expressionList() == null ? Compat.listOf() : args.expressionList().expression();
        this.arguments = new CommaList(source.tokens, args.getStart().getTokenIndex(), expressions);
    }

    /** メソッド名。new の場合はクラス名。this(...) と super(...) は "this" / "super"。 */
    public String name() {
        return name;
    }

    /** new による生成なら true。 */
    public boolean isCreation() {
        return creation;
    }

    /** 書き換え前の実引数の個数。 */
    public int argumentCount() {
        return arguments.size();
    }

    /** 書き換え前の実引数のノード（書かれた順）。引数がなければ空。読むだけでなく、置き換えにも使える。 */
    public List<Node> arguments() {
        return expressions.stream().map(e -> source.node(e)).collect(java.util.stream.Collectors.toList());
    }

    /** この呼び出しを囲んでいるクラス（インターフェース、enum、record）の名前。なければ空文字列。 */
    public String enclosingClassName() {
        return JavaSource.enclosingClassName(context);
    }

    /** 元の記述。 */
    public String text() {
        return source.tokens.getText(context);
    }

    /** この編集対象に対応するパース木のノード。型の解決などから使う。 */
    public ParserRuleContext context() {
        return context;
    }

    /** この呼び出しのノード。囲んでいる文を探すときなどに使う。 */
    public Node node() {
        return source.node(context);
    }

    /** この呼び出しの構文のクラス（MethodCall、ConstructorCall、ObjectCreation のどれか）。 */
    public Expression ast() {
        return (Expression) source.astTree().enclosing(context);
    }

    /** 元の記述の行番号（1 始まり）。 */
    public int line() {
        return context.getStart().getLine();
    }

    public CallEdit rename(String newName) {
        if (nameToken == null) {
            throw new UnsupportedOperationException("cannot rename: " + name);
        }
        this.newName = newName;
        return this;
    }

    /** 書き換え前の index 番目の前に実引数を追加する（index == argumentCount() なら末尾）。 */
    public CallEdit addArgument(int index, String code) {
        arguments.add(index, code);
        return this;
    }

    /** 末尾に実引数を追加する。 */
    public CallEdit addArgument(String code) {
        return addArgument(arguments.size(), code);
    }

    /** 書き換え前の index 番目の実引数を削除する。 */
    public CallEdit removeArgument(int index) {
        arguments.remove(index);
        return this;
    }

    boolean apply(Rewriter rw) {
        boolean changed = false;
        if (newName != null) {
            rw.replace(nameToken, newName);
            changed = true;
        }
        return arguments.apply(rw) | changed;
    }
}
