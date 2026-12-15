package jedit;

import org.antlr.v4.runtime.ParserRuleContext;

/** ファイル全体。構文のクラスの木の根で、parent() は null。 */
public final class CompilationUnit extends AstNode {
    CompilationUnit(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }
}
