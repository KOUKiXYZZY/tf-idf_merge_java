package jedit.ast.stmt;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** try 文の catch 1 つ（{@code catch (A | B e) { }}）。 */
public final class CatchClause extends AstNode {
    CatchClause(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 受け取る変数の名前。 */
    public String parameterName() {
        return clause().identifier().getText();
    }

    /** 受け取る例外の型を、書かれた順に（{@code A | B} なら A、B）。 */
    public List<Type> exceptionTypes() {
        return parts(clause().catchType().qualifiedName(), Type.class);
    }

    /** 本体。 */
    public Block body() {
        return part(clause().block(), Block.class);
    }

    private JavaParser.CatchClauseContext clause() {
        return (JavaParser.CatchClauseContext) context;
    }
}
