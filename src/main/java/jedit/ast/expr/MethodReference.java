package jedit.ast.expr;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** メソッド参照（{@code a::b}、{@code String::valueOf}、{@code T::new}）。 */
public final class MethodReference extends Expression {
    MethodReference(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** :: の前（Expression か Type）。 */
    public AstNode maeNoShiki() {
        JavaParser.MethodReferenceExpressionContext m = reference();
        if (m.expression() != null) {
            return part(m.expression(), AstNode.class);
        }
        return part(m.typeType() != null ? m.typeType() : m.classType(), AstNode.class);
    }

    /** :: の後ろの名前。{@code T::new} なら {@code new}。 */
    public String name() {
        JavaParser.MethodReferenceExpressionContext m = reference();
        return m.identifier() != null ? m.identifier().getText() : m.NEW().getText();
    }

    /** :: の後ろの型引数を順に（{@code this::<T>foo} の T）。なければ空。 */
    public List<Type> typeArguments() {
        JavaParser.TypeArgumentsContext arguments = reference().typeArguments();
        return arguments == null ? new ArrayList<>() : parts(arguments.typeArgument(), Type.class);
    }

    private JavaParser.MethodReferenceExpressionContext reference() {
        return (JavaParser.MethodReferenceExpressionContext) context;
    }
}
