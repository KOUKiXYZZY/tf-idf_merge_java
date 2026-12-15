package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/**
 * {@code super.foo()} や {@code super.x} の {@code super}。
 * {@code A.super.foo()} の {@code A.super} はまとまったノードがないので、このクラスにはならない
 * （MethodCall.isQualifiedSuper() と FieldAccess.isQualifiedSuper() で見分ける）。
 */
public final class Super extends Expression {
    Super(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }
}
