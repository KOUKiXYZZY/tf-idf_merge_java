package jedit.ast.decl;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Annotation;
import jedit.ast.AstNode;
import jedit.ast.expr.Expression;
import jedit.parser.JavaParser;

/** enum の定数（{@code A(1) { ... }}）。 */
public final class EnumConstant extends AstNode {
    EnumConstant(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 定数の名前。 */
    public String name() {
        return constant().identifier().getText();
    }

    /** 実引数を順に。かっこがなければ空。 */
    public List<Expression> arguments() {
        JavaParser.ArgumentsContext arguments = constant().arguments();
        if (arguments == null || arguments.expressionList() == null) {
            return new ArrayList<>();
        }
        return parts(arguments.expressionList().expression(), Expression.class);
    }

    /** 本体（{@code { ... }}）に書かれた宣言を順に。本体がなければ空。 */
    public List<Decl> members() {
        return AstDeclarations.members(this, constant().classBody());
    }

    /** 定数の前に書かれたアノテーション。 */
    public List<Annotation> annotations() {
        return parts(constant().annotation(), Annotation.class);
    }

    private JavaParser.EnumConstantContext constant() {
        return (JavaParser.EnumConstantContext) context;
    }
}
