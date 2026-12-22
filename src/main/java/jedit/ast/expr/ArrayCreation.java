package jedit.ast.expr;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstParts;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** 配列の生成（{@code new int[3][]}、{@code new int[] {1, 2}}）。 */
public final class ArrayCreation extends Expression {
    ArrayCreation(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 要素の型（new の後ろの、[] を除いた型の記述）。 */
    public Type elementType() {
        return part(creator().createdName(), Type.class);
    }

    /** 大きさを書いた式を順に（{@code new int[3][]} なら {@code 3}）。 */
    public List<Expression> dimensions() {
        return parts(creator().arrayCreatorRest().expression(), Expression.class);
    }

    /** 次元の数（[ の数）。 */
    public int dimensionCount() {
        return AstParts.count(creator().arrayCreatorRest(), JavaParser.LBRACK);
    }

    /** 初期値（{@code {1, 2}}）。なければ null。 */
    public ArrayInitializer initializer() {
        return part(creator().arrayCreatorRest().arrayInitializer(), ArrayInitializer.class);
    }

    private JavaParser.CreatorContext creator() {
        return ((JavaParser.ObjectCreationExpressionContext) context).creator();
    }
}
