package jedit.ast.stmt;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/** try 文（資源のない形も、{@code try (...)} の形も）。 */
public final class Try extends Statement {
    Try(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** {@code try (...)} の中の資源を順に。資源のない形なら空。 */
    public List<Resource> resources() {
        JavaParser.ResourceSpecificationContext spec = statementContext().resourceSpecification();
        if (spec == null) {
            return new ArrayList<>();
        }
        return parts(spec.resources().resource(), Resource.class);
    }

    /** try の本体。 */
    public Block block() {
        return part(statementContext().block(), Block.class);
    }

    /** catch を順に。なければ空。 */
    public List<CatchClause> catches() {
        return parts(statementContext().catchClause(), CatchClause.class);
    }

    /** finally の本体。なければ null。 */
    public Block finallyBlock() {
        JavaParser.FinallyBlockContext f = statementContext().finallyBlock();
        return f == null ? null : part(f.block(), Block.class);
    }
}
