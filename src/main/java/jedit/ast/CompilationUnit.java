package jedit.ast;

import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.decl.TypeDecl;
import jedit.parser.JavaParser;

/** ファイル全体。構文のクラスの木の根で、parent() は null。 */
public final class CompilationUnit extends AstNode {
    CompilationUnit(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** package の宣言。なければ null。 */
    public PackageDecl packageDecl() {
        return part(unit().packageDeclaration(), PackageDecl.class);
    }

    /** import の宣言を順に（module-info.java の import を含む）。なければ空。 */
    public List<ImportDecl> imports() {
        JavaParser.ModularCompulationUnitContext modular = unit().modularCompulationUnit();
        return parts(modular != null ? modular.importDeclaration() : unit().importDeclaration(), ImportDecl.class);
    }

    /** トップレベルの型の宣言を順に（; だけのものは入らない）。なければ空。 */
    public List<TypeDecl> types() {
        return parts(unit().typeDeclaration(), TypeDecl.class);
    }

    private JavaParser.CompilationunitContext unit() {
        return (JavaParser.CompilationunitContext) context;
    }
}
