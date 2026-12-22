package jedit.ast.expr;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;

/** フィールドの参照（{@code a.b}、{@code super.x}、{@code A.super.x}）。名前だけの {@code x} は Name。 */
public final class FieldAccess extends Expression {
    FieldAccess(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** . の前の式（{@code a.b} の {@code a}）。{@code A.super.x} なら {@code A}。 */
    public Expression scope() {
        return part(AstExpressions.scope(context), Expression.class);
    }

    /** フィールドの名前。 */
    public String name() {
        return AstExpressions.name(AstExpressions.invocation(context)).getText();
    }

    /** {@code A.super.x} の形か。そのとき scope() は {@code A}。 */
    public boolean isQualifiedSuper() {
        return AstExpressions.isQualifiedSuper(context);
    }
}
