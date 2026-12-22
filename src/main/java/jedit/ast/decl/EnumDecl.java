package jedit.ast.decl;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** enum の宣言。members() は定数の後ろの {@code ;} より後ろに書かれた宣言で、定数は constants()。 */
public final class EnumDecl extends TypeDecl {
    EnumDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** implements の後ろの型を順に。なければ空。 */
    public List<Type> interfaces() {
        return AstDeclarations.typesAfter(this, declarationNode(), JavaParser.IMPLEMENTS);
    }

    /** 定数を順に。 */
    public List<EnumConstant> constants() {
        JavaParser.EnumConstantsContext constants = enumDeclaration().enumConstants();
        return constants == null ? new ArrayList<>() : parts(constants.enumConstant(), EnumConstant.class);
    }

    @Override
    ParserRuleContext body() {
        return enumDeclaration().enumBodyDeclarations();
    }

    private JavaParser.EnumDeclarationContext enumDeclaration() {
        return (JavaParser.EnumDeclarationContext) declarationNode();
    }
}
