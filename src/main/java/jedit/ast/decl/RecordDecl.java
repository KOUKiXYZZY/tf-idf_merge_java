package jedit.ast.decl;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Parameter;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/** record の宣言。 */
public final class RecordDecl extends TypeDecl {
    RecordDecl(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 要素（{@code record P(int a, String b)} の {@code int a} と {@code String b}）を順に。 */
    public List<Parameter> components() {
        JavaParser.RecordComponentListContext list = recordDeclaration().recordHeader().recordComponentList();
        return list == null ? new ArrayList<>() : parts(list.recordComponent(), Parameter.class);
    }

    /** implements の後ろの型を順に。なければ空。 */
    public List<Type> interfaces() {
        return AstDeclarations.typesAfter(this, declarationNode(), JavaParser.IMPLEMENTS);
    }

    @Override
    ParserRuleContext body() {
        return recordDeclaration().recordBody();
    }

    private JavaParser.RecordDeclarationContext recordDeclaration() {
        return (JavaParser.RecordDeclarationContext) declarationNode();
    }
}
