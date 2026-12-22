package jedit.ast.stmt;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.expr.Expression;
import jedit.ast.expr.Literal;
import jedit.parser.JavaParser;

/**
 * switch の case 1 つ分（default を含む。switch 式のものも）。指すノードは文法の木のとおりで、次のどれか:
 * <ul>
 * <li>古い形の switchBlockStatementGroup（{@code case 1: case 2: 文}）。ラベルが並んでいても 1 つになる。</li>
 * <li>switch 式の形の switchLabeledRule（{@code case 1 -> 文}、{@code case 1: 文}）。</li>
 * <li>古い形の最後に文なしで書かれた switchLabel（{@code case 1}）。</li>
 * </ul>
 * 最後に文のない case があると、この文法では switch 全体が switchLabeledRule の並びとして読まれ、case ごとに 1 つになる。
 */
public final class SwitchCase extends AstNode {
    SwitchCase(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /**
     * case の後ろに書かれた式、型（古い形の {@code case String s:} の String）、パターンを、書かれた順に。
     * default と、{@code case null, default} の null は入らない（null は hasNull() で分かる）。
     */
    public List<AstNode> labels() {
        List<ParserRuleContext> labels = new ArrayList<>();
        if (context instanceof JavaParser.SwitchLabeledRuleContext) {
            JavaParser.SwitchLabeledRuleContext r = (JavaParser.SwitchLabeledRuleContext) context;
            if (r.expressionList() != null) {
                labels.addAll(r.expressionList().expression());
            }
            for (JavaParser.CasePatternContext p : r.casePattern()) {
                labels.add(p.pattern());
            }
        } else {
            for (JavaParser.SwitchLabelContext l : switchLabels()) {
                labels.add(l.expression() != null ? l.expression() : l.typeType());
            }
        }
        return parts(labels, AstNode.class);
    }

    /** default があるか（{@code case null, default} を含む）。 */
    public boolean isDefault() {
        if (context instanceof JavaParser.SwitchLabeledRuleContext) {
            return ((JavaParser.SwitchLabeledRuleContext) context).DEFAULT() != null;
        }
        for (JavaParser.SwitchLabelContext l : switchLabels()) {
            if (l.DEFAULT() != null) {
                return true;
            }
        }
        return false;
    }

    /** null のラベルがあるか（{@code case null ->} のように式として読まれたものも、{@code case null, default} も）。 */
    public boolean hasNull() {
        if (context instanceof JavaParser.SwitchLabeledRuleContext
                && ((JavaParser.SwitchLabeledRuleContext) context).NULL_LITERAL() != null) {
            return true;
        }
        for (AstNode label : labels()) {
            if (label instanceof Literal && ((Literal) label).kind() == Literal.Kind.NULL) {
                return true;
            }
        }
        return false;
    }

    /** 古い形の {@code case String s:} の変数の名前（s）。ほかの形なら null（パターンの変数は MatchPattern にある）。 */
    public String variableName() {
        for (JavaParser.SwitchLabelContext l : switchLabels()) {
            if (l.varName != null) {
                return l.varName.getText();
            }
        }
        return null;
    }

    /** {@code ->} で書かれているか。 */
    public boolean isArrow() {
        return context instanceof JavaParser.SwitchLabeledRuleContext
                && ((JavaParser.SwitchLabeledRuleContext) context).ARROW() != null;
    }

    /** {@code when} の後ろの条件の式。なければ null。 */
    public Expression guard() {
        if (context instanceof JavaParser.SwitchLabeledRuleContext) {
            JavaParser.GuardContext guard = ((JavaParser.SwitchLabeledRuleContext) context).guard();
            return guard == null ? null : part(guard.expression(), Expression.class);
        }
        return null;
    }

    /** ラベルの右側または下に並ぶ文。{@code case A -> { ... }} なら、その Block 1 つ。なければ空。 */
    public List<Statement> statements() {
        List<ParserRuleContext> statements = new ArrayList<>();
        if (context instanceof JavaParser.SwitchBlockStatementGroupContext) {
            statements = AstStatements.statementNodes(
                    ((JavaParser.SwitchBlockStatementGroupContext) context).blockStatement());
        } else if (context instanceof JavaParser.SwitchLabeledRuleContext) {
            JavaParser.SwitchRuleOutcomeContext outcome = ((JavaParser.SwitchLabeledRuleContext) context).switchRuleOutcome();
            if (outcome.block() != null) {
                statements.add(outcome.block());
            } else {
                statements = AstStatements.statementNodes(outcome.blockStatement());
            }
        }
        return parts(statements, Statement.class);
    }

    /** 古い形のラベル。switchLabeledRule なら空。 */
    private List<JavaParser.SwitchLabelContext> switchLabels() {
        if (context instanceof JavaParser.SwitchBlockStatementGroupContext) {
            return ((JavaParser.SwitchBlockStatementGroupContext) context).switchLabel();
        }
        List<JavaParser.SwitchLabelContext> labels = new ArrayList<>();
        if (context instanceof JavaParser.SwitchLabelContext) {
            labels.add((JavaParser.SwitchLabelContext) context);
        }
        return labels;
    }

    /** 内部用。switch 文（古い形の statement）か switchExpression の直下の、SwitchCase になるノードを順に。 */
    public static List<ParserRuleContext> caseNodes(ParserRuleContext switchNode) {
        List<ParserRuleContext> cases = new ArrayList<>();
        for (ParseTree child : switchNode.children) {
            if (child instanceof JavaParser.SwitchBlockStatementGroupContext
                    || child instanceof JavaParser.SwitchLabelContext
                    || child instanceof JavaParser.SwitchLabeledRuleContext) {
                cases.add((ParserRuleContext) child);
            }
        }
        return cases;
    }
}
