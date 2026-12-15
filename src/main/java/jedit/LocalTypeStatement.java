package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/** メソッドの中で宣言したクラスなど（ローカルの型）の文。指すノードは blockStatement。 */
public final class LocalTypeStatement extends Statement {
    LocalTypeStatement(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 宣言された型。 */
    public TypeDecl declaration() {
        return part(((JavaParser.BlockStatementContext) context).localTypeDeclaration(), TypeDecl.class);
    }
}
