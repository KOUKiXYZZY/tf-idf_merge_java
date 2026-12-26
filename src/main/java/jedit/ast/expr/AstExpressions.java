package jedit.ast.expr;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.ast.AstNode;
import jedit.parser.JavaParser;

/**
 * 内部用。式のノードから、それを指すクラスを決める。
 *
 * 呼び出しとフィールドの参照は、名前と実引数が文法のどのノードに入るかが形ごとに違う
 * （methodCall、super の後ろの superSuffix、型引数の後ろの explicitGenericInvocationSuffix、primary）。
 * invocation() でそのノードを取り出し、どこに現れても同じ分け方にする:
 * 実引数だけなら ConstructorCall、名前と実引数なら MethodCall、名前だけなら FieldAccess。
 */
public final class AstExpressions {
    /** 代入の演算子。BinaryOperatorExpression のうち、これらは Assignment、ほかは Binary。 */
    private static final Set<String> ASSIGNMENT_OPERATORS = new HashSet<>(Arrays.asList(
            "=", "+=", "-=", "*=", "/=", "&=", "|=", "^=", ">>=", ">>>=", "<<=", "%="));

    private AstExpressions() {
    }

    /** 内部用。式のノード（配列の初期値を含む）なら対応するクラス。違えば null。 */
    public static AstNode create(JavaSource source, ParserRuleContext context) {
        if (context instanceof JavaParser.PrimaryExpressionContext) {
            JavaParser.PrimaryContext p = ((JavaParser.PrimaryExpressionContext) context).primary();
            if (p.expression() != null) {
                return new Parenthesized(source, context);
            }
            if (p.nonWildcardTypeArguments() != null) {
                return invocationOf(source, context);
            }
            if (p.THIS() != null) {
                return new This(source, context);
            }
            if (p.SUPER() != null) {
                return new Super(source, context);
            }
            if (p.literal() != null) {
                return new Literal(source, context);
            }
            if (p.identifier() != null) {
                return new Name(source, context);
            }
            if (p.typeTypeOrVoid() != null) {
                return new ClassLiteral(source, context);
            }
            return null;
        }
        if (context instanceof JavaParser.SquareBracketExpressionContext) {
            return new ArrayAccess(source, context);
        }
        if (context instanceof JavaParser.MemberReferenceExpressionContext) {
            JavaParser.MemberReferenceExpressionContext m = (JavaParser.MemberReferenceExpressionContext) context;
            if (m.THIS() != null) {
                return new This(source, context);
            }
            if (m.NEW() != null) {
                return new ObjectCreation(source, context);
            }
            return invocationOf(source, context);
        }
        if (context instanceof JavaParser.MethodCallExpressionContext) {
            return invocationOf(source, context);
        }
        if (context instanceof JavaParser.MethodReferenceExpressionContext) {
            return new MethodReference(source, context);
        }
        if (context instanceof JavaParser.ObjectCreationExpressionContext) {
            boolean array = ((JavaParser.ObjectCreationExpressionContext) context).creator().arrayCreatorRest() != null;
            return array ? new ArrayCreation(source, context) : new ObjectCreation(source, context);
        }
        if (context instanceof JavaParser.UnaryOperatorExpressionContext
                || context instanceof JavaParser.PostIncrementDecrementOperatorExpressionContext) {
            return new Unary(source, context);
        }
        if (context instanceof JavaParser.BinaryOperatorExpressionContext) {
            boolean assignment = ASSIGNMENT_OPERATORS.contains(Binary.operator(context));
            return assignment ? new Assignment(source, context) : new Binary(source, context);
        }
        if (context instanceof JavaParser.InstanceOfOperatorExpressionContext) {
            return new InstanceOf(source, context);
        }
        if (context instanceof JavaParser.TernaryExpressionContext) {
            return new Conditional(source, context);
        }
        if (context instanceof JavaParser.CastExpressionContext) {
            return new Cast(source, context);
        }
        if (context instanceof JavaParser.ExpressionSwitchContext) {
            return new SwitchExpression(source, context);
        }
        if (context instanceof JavaParser.ExpressionLambdaContext) {
            return new Lambda(source, context);
        }
        if (context instanceof JavaParser.ArrayInitializerContext
                || context instanceof JavaParser.ElementValueArrayInitializerContext) {
            return new ArrayInitializer(source, context);
        }
        if (context instanceof JavaParser.AnnotationValueContext) {
            boolean array = ((JavaParser.AnnotationValueContext) context).LBRACE() != null;
            return array ? new ArrayInitializer(source, context) : null;
        }
        return null;
    }

    /** 名前と実引数の有無で、呼び出しかフィールドの参照のクラスを作る。 */
    private static AstNode invocationOf(JavaSource source, ParserRuleContext context) {
        ParserRuleContext invocation = invocation(context);
        if (invocation == null) {
            return null;
        }
        boolean named = name(invocation) != null;
        boolean called = arguments(invocation) != null;
        if (called) {
            return named ? new MethodCall(source, context) : new ConstructorCall(source, context);
        }
        return named ? new FieldAccess(source, context) : null;
    }

    /**
     * 呼び出しやフィールドの参照の、名前と実引数を直接の子に持つノード。
     * methodCall、superSuffix、explicitGenericInvocationSuffix、primary（{@code <T>this(...)}）、
     * MemberReferenceExpression（{@code a.b} の形）のどれか。式がその形でなければ null。
     */
    static ParserRuleContext invocation(ParserRuleContext expression) {
        if (expression instanceof JavaParser.MethodCallExpressionContext) {
            return ((JavaParser.MethodCallExpressionContext) expression).methodCall();
        }
        if (expression instanceof JavaParser.MemberReferenceExpressionContext) {
            JavaParser.MemberReferenceExpressionContext m = (JavaParser.MemberReferenceExpressionContext) expression;
            if (m.methodCall() != null) {
                return m.methodCall();
            }
            if (m.superSuffix() != null) {
                return m.superSuffix();
            }
            if (m.explicitGenericInvocation() != null) {
                return suffix(m.explicitGenericInvocation().explicitGenericInvocationSuffix());
            }
            return m.identifier() != null ? m : null;
        }
        if (expression instanceof JavaParser.PrimaryExpressionContext) {
            JavaParser.PrimaryContext p = ((JavaParser.PrimaryExpressionContext) expression).primary();
            if (p.nonWildcardTypeArguments() == null) {
                return null;
            }
            return p.explicitGenericInvocationSuffix() != null ? suffix(p.explicitGenericInvocationSuffix()) : p;
        }
        return null;
    }

    /** 型引数の後ろ: super の後ろならその superSuffix、名前の呼び出しならそれ自身。 */
    private static ParserRuleContext suffix(JavaParser.ExplicitGenericInvocationSuffixContext suffix) {
        return suffix.superSuffix() != null ? suffix.superSuffix() : suffix;
    }

    /** invocation() のノードの名前。なければ null。 */
    static JavaParser.IdentifierContext name(ParserRuleContext invocation) {
        return invocation.getRuleContext(JavaParser.IdentifierContext.class, 0);
    }

    /** invocation() のノードの実引数（かっこを含む）。なければ null。 */
    static JavaParser.ArgumentsContext arguments(ParserRuleContext invocation) {
        return invocation.getRuleContext(JavaParser.ArgumentsContext.class, 0);
    }

    /** {@code A.super.foo()} や {@code A.super.x} の形か（super の前に式がある）。 */
    static boolean isQualifiedSuper(ParserRuleContext expression) {
        return expression instanceof JavaParser.MemberReferenceExpressionContext
                && invocation(expression) instanceof JavaParser.SuperSuffixContext;
    }

    /** 式の前の部分（{@code a.b} の a、{@code obj.foo()} の obj）。. のない形なら null。 */
    static ParserRuleContext maeNoShiki(ParserRuleContext expression) {
        if (expression instanceof JavaParser.MemberReferenceExpressionContext) {
            return ((JavaParser.MemberReferenceExpressionContext) expression).expression();
        }
        return null;
    }
}
