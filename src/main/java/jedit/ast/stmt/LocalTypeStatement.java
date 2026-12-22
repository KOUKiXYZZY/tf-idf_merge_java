package jedit.ast.stmt;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.decl.TypeDecl;
import jedit.parser.JavaParser;

/**
 * メソッドの中で宣言したクラスなど（ローカルの型）の文。指すノードは blockStatement。
 * 文が並ぶ所にあるとき、remove()、insertBefore、insertAfter は宣言（declaration()）のものと同じに動く
 * （前に入れるのは直前の Javadoc の前、消すのは Javadoc ごと）。
 */
public final class LocalTypeStatement extends Statement {
    LocalTypeStatement(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 宣言された型。 */
    public TypeDecl declaration() {
        return part(((JavaParser.BlockStatementContext) context).localTypeDeclaration(), TypeDecl.class);
    }

    /**
     * この文を、宣言の直前の Javadoc ごと消す（declaration().remove() と同じ。両方呼んでもよい）。
     * replace と両方呼ばれたら remove が優先する。
     */
    @Override
    public void remove() {
        if (!inList()) {
            super.remove();
            return;
        }
        markRemoved();
        declaration().remove();
    }

    /** この文の前に入れる（declaration().insertBefore と同じ。直前の Javadoc があればその前）。 */
    @Override
    public AstNode insertBefore(String code) {
        if (!inList()) {
            return super.insertBefore(code);
        }
        declaration().insertBefore(code);
        return this;
    }

    /** この文の後ろに入れる（declaration().insertAfter と同じ）。 */
    @Override
    public AstNode insertAfter(String code) {
        if (!inList()) {
            return super.insertAfter(code);
        }
        declaration().insertAfter(code);
        return this;
    }
}
