package jedit.ast;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.JavaSource;
import jedit.ast.expr.MatchPattern;
import jedit.parser.JavaParser;

/**
 * 内部用。型、アノテーション、仮引数、型引数の宣言、パターン、変数と、ファイルの先頭（package、import）のノードから、
 * それを指すクラスを決める。
 *
 * 型は書かれる所ごとに文法のノードが違う（typeTypeOrVoid、typeArgument、typeType、throws と catch の qualifiedName、
 * new の後ろの createdName、try の資源の classOrInterfaceType、{@code T::new} の classType）。
 * 1 つの型の記述に Type が 1 つだけになるよう、外側のノードが Type になるときは、その中身の typeType を Type にしない。
 */
public final class AstParts {
    private AstParts() {
    }

    /** 部品のノードなら対応するクラス。違えば null。 */
    static AstNode create(JavaSource source, ParserRuleContext context) {
        ParserRuleContext parent = context.getParent();
        if (context instanceof JavaParser.PackageDeclarationContext) {
            return new PackageDecl(source, context);
        }
        if (context instanceof JavaParser.ImportDeclarationContext) {
            return new ImportDecl(source, context);
        }
        if (context instanceof JavaParser.TypeTypeOrVoidContext
                || context instanceof JavaParser.TypeArgumentContext
                || context instanceof JavaParser.CreatedNameContext) {
            return new Type(source, context);
        }
        if (context instanceof JavaParser.TypeTypeContext) {
            if (parent instanceof JavaParser.TypeTypeOrVoidContext || isNonWildcardArgument(parent)) {
                return null; // 外側のノードが同じ型の Type になる
            }
            if (isPatternType(context)) {
                return new MatchPattern(source, context);
            }
            return new Type(source, context);
        }
        if (context instanceof JavaParser.QualifiedNameContext) {
            boolean typeName = parent instanceof JavaParser.QualifiedNameListContext
                    || parent instanceof JavaParser.CatchTypeContext;
            return typeName ? new Type(source, context) : null;
        }
        if (context instanceof JavaParser.ClassOrInterfaceTypeContext) {
            return parent instanceof JavaParser.ResourceContext ? new Type(source, context) : null;
        }
        if (context instanceof JavaParser.ClassTypeContext) {
            return parent instanceof JavaParser.MethodReferenceExpressionContext ? new Type(source, context) : null;
        }
        if (context instanceof JavaParser.PatternContext) {
            return new MatchPattern(source, context);
        }
        if (context instanceof JavaParser.TypeParameterContext) {
            return new TypeParameter(source, context);
        }
        if (context instanceof JavaParser.AnnotationContext) {
            return new Annotation(source, context);
        }
        if (context instanceof JavaParser.FormalParameterContext
                || context instanceof JavaParser.RecordComponentContext
                || context instanceof JavaParser.LambdaLVTIParameterContext) {
            return new Parameter(source, context);
        }
        if (context instanceof JavaParser.IdentifierContext) {
            return parent instanceof JavaParser.LambdaParametersContext ? new Parameter(source, context) : null;
        }
        if (context instanceof JavaParser.VariableDeclaratorContext) {
            // パターンの中の変数（instanceof final String s の s）は Variable にしない
            return parent.getParent() instanceof JavaParser.PatternContext ? null : new Variable(source, context);
        }
        if (context instanceof JavaParser.ConstantDeclaratorContext) {
            return new Variable(source, context);
        }
        if (context instanceof JavaParser.LocalVariableDeclarationContext) {
            // var x = ... の形だけ。型を書く形は、中の variableDeclarator が Variable になる
            return ((JavaParser.LocalVariableDeclarationContext) context).VAR() != null ? new Variable(source, context) : null;
        }
        return null;
    }

    /** ワイルドカードでない型引数（中身の typeType と同じ範囲）か。 */
    private static boolean isNonWildcardArgument(ParserRuleContext context) {
        return context instanceof JavaParser.TypeArgumentContext
                && ((JavaParser.TypeArgumentContext) context).QUESTION() == null;
    }

    /**
     * instanceof の直下の typeType で、{@code String s} のように型と変数名が 1 つの型として読まれたものか。
     * classType の最後の typeIdentifier の直前が、. ではなく前の型の名前か型引数のときに、そう読まれている。
     */
    static boolean isPatternType(ParserRuleContext typeType) {
        if (!(typeType.getParent() instanceof JavaParser.InstanceOfOperatorExpressionContext)) {
            return false;
        }
        JavaParser.ClassTypeContext classType = classType((JavaParser.TypeTypeContext) typeType);
        if (classType == null) {
            return false;
        }
        List<JavaParser.TypeIdentifierContext> ids = classType.typeIdentifier();
        JavaParser.TypeIdentifierContext last = ids.get(ids.size() - 1);
        int index = classType.children.indexOf(last);
        if (index == 0) {
            return false;
        }
        ParseTree before = classType.getChild(index - 1);
        return before instanceof JavaParser.TypeIdentifierContext || before instanceof JavaParser.TypeArgumentsContext;
    }

    /** 内部用。typeType のクラス型の部分。基本型なら null。 */
    public static JavaParser.ClassTypeContext classType(JavaParser.TypeTypeContext typeType) {
        return typeType.classOrInterfaceType() == null ? null : typeType.classOrInterfaceType().classType();
    }

    /**
     * 内部用。型の名前: 型引数、[]、アノテーションを除いた名前を . でつないだもの。
     * dropLast なら、classType の最後の名前を除く（{@code String s} の形のパターンの型の名前）。
     */
    public static String name(ParserRuleContext type, boolean dropLast) {
        if (type instanceof JavaParser.TypeTypeContext) {
            JavaParser.TypeTypeContext t = (JavaParser.TypeTypeContext) type;
            return t.primitiveType() != null ? t.primitiveType().getText() : name(classType(t), dropLast);
        }
        StringBuilder name = new StringBuilder();
        List<ParseTree> names = new ArrayList<>();
        collectNames(type, names);
        int count = dropLast ? names.size() - 1 : names.size();
        for (int i = 0; i < count; i++) {
            if (name.length() > 0) {
                name.append('.');
            }
            name.append(names.get(i).getText());
        }
        return name.toString();
    }

    /** classType、createdName、qualifiedName の中の名前（identifier と typeIdentifier）を順に集める。型引数とアノテーションの中には下りない。 */
    private static void collectNames(ParserRuleContext context, List<ParseTree> names) {
        for (ParseTree child : context.children) {
            if (child instanceof JavaParser.IdentifierContext || child instanceof JavaParser.TypeIdentifierContext
                    || child instanceof JavaParser.PrimitiveTypeContext) {
                names.add(child);
            } else if (child instanceof JavaParser.PackageNameContext) {
                collectNames((ParserRuleContext) child, names);
            }
        }
    }

    /** 内部用。直下にある、このトークンの数。 */
    public static int count(ParserRuleContext context, int tokenType) {
        int n = 0;
        for (ParseTree child : context.children) {
            if (child instanceof TerminalNode && ((TerminalNode) child).getSymbol().getType() == tokenType) {
                n++;
            }
        }
        return n;
    }
}
