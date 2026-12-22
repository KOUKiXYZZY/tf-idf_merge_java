package jedit.ast.expr;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.Parameter;
import jedit.parser.JavaParser;

/** ラムダ式（{@code x -> x + 1}、{@code (a, b) -> { }}）。 */
public final class Lambda extends Expression {
    Lambda(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 引数を順に。 */
    public List<Parameter> parameters() {
        JavaParser.LambdaParametersContext p = lambda().lambdaParameters();
        List<ParserRuleContext> parameters = new ArrayList<>(p.identifier());
        if (p.formalParameterList() != null) {
            parameters.addAll(p.formalParameterList().formalParameter());
        }
        if (p.lambdaLVTIList() != null) {
            parameters.addAll(p.lambdaLVTIList().lambdaLVTIParameter());
        }
        return parts(parameters, Parameter.class);
    }

    /** 本体（Expression か Block）。 */
    public AstNode body() {
        JavaParser.LambdaBodyContext body = lambda().lambdaBody();
        return part(body.expression() != null ? body.expression() : body.block(), AstNode.class);
    }

    private JavaParser.LambdaExpressionContext lambda() {
        return ((JavaParser.ExpressionLambdaContext) context).lambdaExpression();
    }
}
