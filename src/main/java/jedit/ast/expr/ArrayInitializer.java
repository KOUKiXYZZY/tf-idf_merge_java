package jedit.ast.expr;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.Annotation;
import jedit.ast.AstNode;
import jedit.parser.JavaParser;

/** 配列の初期値（{@code {1, 2}}）。変数の初期値と、アノテーションの値（{@code @A({1, 2})}、{@code default {}}）のもの。 */
public final class ArrayInitializer extends Expression {
    ArrayInitializer(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /** 要素を順に（式、入れ子の初期値、アノテーションのどれか）。 */
    public List<AstNode> elements() {
        List<AstNode> result = new ArrayList<>();
        if (context instanceof JavaParser.ArrayInitializerContext) {
            for (JavaParser.VariableInitializerContext v : ((JavaParser.ArrayInitializerContext) context).variableInitializer()) {
                add(result, part((ParserRuleContext) v.getChild(0), AstNode.class));
            }
        } else if (context instanceof JavaParser.AnnotationValueContext) {
            for (JavaParser.AnnotationValueContext v : ((JavaParser.AnnotationValueContext) context).annotationValue()) {
                add(result, Annotation.valueOf(this, v));
            }
        } else {
            for (JavaParser.ElementValueContext v : ((JavaParser.ElementValueArrayInitializerContext) context).elementValue()) {
                add(result, part((ParserRuleContext) v.getChild(0), AstNode.class));
            }
        }
        return result;
    }

    private static void add(List<AstNode> list, AstNode node) {
        if (node != null) {
            list.add(node);
        }
    }
}
