package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.parser.JavaParser;

/** 初期化子（{@code static { }} と {@code { }}）。modifiers() は {@code static} か空なので、isStatic() で見分けられる。 */
public final class Initializer extends Decl {
    Initializer(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 本体。 */
    public Block body() {
        return part(((JavaParser.ClassBodyDeclarationContext) context).block(), Block.class);
    }
}
