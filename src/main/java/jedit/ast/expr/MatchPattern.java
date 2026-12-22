package jedit.ast.expr;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.ast.AstParts;
import jedit.ast.Type;
import jedit.parser.JavaParser;

/**
 * instanceof と case のパターン（{@code String s}、{@code final String s}、{@code Point(int a, int b)}）。
 * 指すノードは文法の pattern か、{@code x instanceof String s} のように型と変数名が 1 つの型として読まれた typeType。
 * 後の形では型だけのノードがないので、type() は null（typeName() で名前は取れる）。
 */
public final class MatchPattern extends AstNode {
    /** 内部用。作るのは AstParts だけ（型かパターンかをそこで決めるため、ほかのクラスと違って public）。 */
    public MatchPattern(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 型の名前（Type.name() と同じ決まり。{@code List<String> s} なら {@code List}）。 */
    public String typeName() {
        if (context instanceof JavaParser.PatternContext) {
            return AstParts.name(((JavaParser.PatternContext) context).typeType(), false);
        }
        return AstParts.name(context, true);
    }

    /** 型。型と変数名が 1 つの型として読まれた形では null。 */
    public Type type() {
        if (context instanceof JavaParser.PatternContext) {
            return part(((JavaParser.PatternContext) context).typeType(), Type.class);
        }
        return null;
    }

    /** 変数の名前。分解の形（{@code Point(int a, int b)}）では null。 */
    public String variableName() {
        if (context instanceof JavaParser.PatternContext) {
            JavaParser.VariableDeclaratorsContext declarators = ((JavaParser.PatternContext) context).variableDeclarators();
            if (declarators == null) {
                return null;
            }
            return declarators.variableDeclarator(0).variableDeclaratorId().identifier().getText();
        }
        List<JavaParser.TypeIdentifierContext> ids =
                AstParts.classType((JavaParser.TypeTypeContext) context).typeIdentifier();
        return ids.get(ids.size() - 1).getText();
    }

    /** 分解の形の、中のパターンを順に。ほかの形なら空。 */
    public List<MatchPattern> components() {
        List<JavaParser.PatternContext> patterns = new ArrayList<>();
        if (context instanceof JavaParser.PatternContext) {
            JavaParser.ComponentPatternListContext list = ((JavaParser.PatternContext) context).componentPatternList();
            if (list != null) {
                for (JavaParser.ComponentPatternContext c : list.componentPattern()) {
                    patterns.add(c.pattern());
                }
            }
        }
        return parts(patterns, MatchPattern.class);
    }
}
