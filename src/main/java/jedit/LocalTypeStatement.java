package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/** メソッドの中で宣言したクラスなど（ローカルの型）の文。指すノードは blockStatement。 */
public final class LocalTypeStatement extends Statement {
    LocalTypeStatement(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }
}
