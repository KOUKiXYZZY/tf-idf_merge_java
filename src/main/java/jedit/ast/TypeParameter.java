package jedit.ast;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** 型引数の宣言 1 つ（{@code <T extends A & B>} の {@code T extends A & B}）。 */
public final class TypeParameter extends AstNode {
    TypeParameter(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 型引数の名前。 */
    public String name() {
        return ((JavaParser.TypeParameterContext) context).identifier().getText();
    }

    /** extends の後ろの型を順に。なければ空。 */
    public List<Type> bounds() {
        JavaParser.TypeBoundContext bound = ((JavaParser.TypeParameterContext) context).typeBound();
        if (bound == null) {
            return new ArrayList<>();
        }
        return parts(bound.typeType(), Type.class);
    }
}
