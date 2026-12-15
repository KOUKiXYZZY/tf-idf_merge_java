package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.parser.JavaParser;

/**
 * 宣言と、ファイルの先頭（package、import）のノードから、それを指すクラスを決める。
 *
 * 宣言は修飾子を含む外側のノード（typeDeclaration、localTypeDeclaration、classBodyDeclaration、interfaceBodyDeclaration、
 * annotationTypeElementDeclaration）を指す。その中から、包むだけのノード（memberDeclaration、genericMethodDeclaration など）を
 * 下りた先が「宣言そのもののノード」（classDeclaration、methodDeclaration など）で、種類はそれで決める。
 * 修飾子は、指すノードから宣言そのもののノードまでの間に、いくつかの階層に分かれて書かれる。
 */
final class AstDeclarations {
    private AstDeclarations() {
    }

    /** 宣言かファイルの先頭のノードなら対応するクラス。違えば null。 */
    static AstNode create(JavaSource source, ParserRuleContext context) {
        if (context instanceof JavaParser.PackageDeclarationContext) {
            return new PackageDecl(source, context);
        }
        if (context instanceof JavaParser.ImportDeclarationContext) {
            return new ImportDecl(source, context);
        }
        if (context instanceof JavaParser.EnumConstantContext) {
            return new EnumConstant(source, context);
        }
        if (context instanceof JavaParser.CompactConstructorDeclarationContext) {
            return new ConstructorDecl(source, context);
        }
        if (context instanceof JavaParser.TypeDeclarationContext
                || context instanceof JavaParser.LocalTypeDeclarationContext
                || context instanceof JavaParser.ClassBodyDeclarationContext
                || context instanceof JavaParser.InterfaceBodyDeclarationContext
                || context instanceof JavaParser.AnnotationTypeElementDeclarationContext) {
            return member(source, context);
        }
        return null;
    }

    /** 修飾子を含む外側のノードを、宣言そのもののノードの種類で分ける。; だけの宣言なら null。 */
    private static AstNode member(JavaSource source, ParserRuleContext context) {
        ParserRuleContext d = declaration(context);
        if (d == null) {
            return null;
        }
        if (d instanceof JavaParser.ClassDeclarationContext) {
            return new ClassDecl(source, context);
        }
        if (d instanceof JavaParser.InterfaceDeclarationContext) {
            return new InterfaceDecl(source, context);
        }
        if (d instanceof JavaParser.EnumDeclarationContext) {
            return new EnumDecl(source, context);
        }
        if (d instanceof JavaParser.RecordDeclarationContext) {
            return new RecordDecl(source, context);
        }
        if (d instanceof JavaParser.AnnotationTypeDeclarationContext) {
            return new AnnotationDecl(source, context);
        }
        if (d instanceof JavaParser.MethodDeclarationContext || d instanceof JavaParser.InterfaceCommonBodyDeclarationContext) {
            return new MethodDecl(source, context);
        }
        if (d instanceof JavaParser.ConstructorDeclarationContext) {
            return new ConstructorDecl(source, context);
        }
        if (d instanceof JavaParser.FieldDeclarationContext || d instanceof JavaParser.ConstDeclarationContext) {
            return new FieldDecl(source, context);
        }
        if (d instanceof JavaParser.BlockContext) {
            return new Initializer(source, context);
        }
        if (d instanceof JavaParser.AnnotationTypeElementRestContext) {
            boolean member = ((JavaParser.AnnotationTypeElementRestContext) d).annotationMethodOrConstantRest()
                    .annotationMethodRest() != null;
            return member ? new AnnotationMember(source, context) : new FieldDecl(source, context);
        }
        return null;
    }

    /**
     * 宣言そのもののノード。包むだけのノードを、最後の子のノードをたどって下りる
     * （修飾子、型引数の宣言は、包むノードの中で宣言そのものより前に書かれる）。
     * 初期化子ならそのブロック、{@code @interface} の要素と定数なら annotationTypeElementRest。; だけの宣言なら null。
     */
    static ParserRuleContext declaration(ParserRuleContext context) {
        ParserRuleContext d = context;
        while (d != null && isWrapper(d)) {
            d = lastRuleChild(d);
        }
        return d;
    }

    /** 宣言そのものを包むだけのノードか。 */
    private static boolean isWrapper(ParserRuleContext context) {
        if (context instanceof JavaParser.AnnotationTypeElementRestContext) {
            return ((JavaParser.AnnotationTypeElementRestContext) context).typeType() == null; // 型の宣言を包む形
        }
        return context instanceof JavaParser.TypeDeclarationContext
                || context instanceof JavaParser.LocalTypeDeclarationContext
                || context instanceof JavaParser.ClassBodyDeclarationContext
                || context instanceof JavaParser.MemberDeclarationContext
                || context instanceof JavaParser.GenericMethodDeclarationContext
                || context instanceof JavaParser.GenericConstructorDeclarationContext
                || context instanceof JavaParser.InterfaceBodyDeclarationContext
                || context instanceof JavaParser.InterfaceMemberDeclarationContext
                || context instanceof JavaParser.InterfaceMethodDeclarationContext
                || context instanceof JavaParser.GenericInterfaceMethodDeclarationContext
                || context instanceof JavaParser.AnnotationTypeElementDeclarationContext;
    }

    /** 最後の子のノード（トークンでないもの）。なければ null。 */
    private static ParserRuleContext lastRuleChild(ParserRuleContext context) {
        if (context.children == null) {
            return null;
        }
        for (int i = context.children.size() - 1; i >= 0; i--) {
            if (context.children.get(i) instanceof ParserRuleContext) {
                return (ParserRuleContext) context.children.get(i);
            }
        }
        return null;
    }

    /**
     * 指すノードから宣言そのもののノードまでの間に書かれた修飾子（modifier、classOrInterfaceModifier、
     * interfaceMethodModifier）と、初期化子の static を、書かれた順に。
     */
    static List<ParseTree> modifiers(ParserRuleContext context) {
        List<ParseTree> result = new ArrayList<>();
        for (ParserRuleContext d = context; d != null && d.children != null; d = isWrapper(d) ? lastRuleChild(d) : null) {
            for (ParseTree child : d.children) {
                boolean initializerStatic = d instanceof JavaParser.ClassBodyDeclarationContext
                        && child instanceof TerminalNode && ((TerminalNode) child).getSymbol().getType() == JavaParser.STATIC;
                if (initializerStatic || child instanceof JavaParser.ModifierContext
                        || child instanceof JavaParser.ClassOrInterfaceModifierContext
                        || child instanceof JavaParser.InterfaceMethodModifierContext) {
                    result.add(child);
                }
            }
        }
        return result;
    }

    /** 修飾子 1 つの中のアノテーション。キーワードなら null。 */
    static JavaParser.AnnotationContext annotationOf(ParseTree modifier) {
        if (modifier instanceof JavaParser.ModifierContext) {
            JavaParser.ClassOrInterfaceModifierContext c = ((JavaParser.ModifierContext) modifier).classOrInterfaceModifier();
            return c == null ? null : c.annotation();
        }
        if (modifier instanceof JavaParser.ClassOrInterfaceModifierContext) {
            return ((JavaParser.ClassOrInterfaceModifierContext) modifier).annotation();
        }
        if (modifier instanceof JavaParser.InterfaceMethodModifierContext) {
            return ((JavaParser.InterfaceMethodModifierContext) modifier).annotation();
        }
        return null;
    }

    /** 本体のノード（classBody など）の直下の宣言を、書かれた順に。; だけの宣言は入らない。body が null なら空。 */
    static List<Decl> members(AstNode owner, ParserRuleContext body) {
        List<ParserRuleContext> members = new ArrayList<>();
        if (body != null) {
            for (ParseTree child : body.children) {
                if (child instanceof ParserRuleContext) {
                    members.add((ParserRuleContext) child);
                }
            }
        }
        return owner.parts(members, Decl.class);
    }

    /** context の直下の、トークン keyword の直後の typeList に書かれた型を順に。なければ空。 */
    static List<Type> typesAfter(AstNode owner, ParserRuleContext context, int keyword) {
        for (int i = 0; i + 1 < context.getChildCount(); i++) {
            ParseTree child = context.getChild(i);
            if (child instanceof TerminalNode && ((TerminalNode) child).getSymbol().getType() == keyword
                    && context.getChild(i + 1) instanceof JavaParser.TypeListContext) {
                return owner.parts(((JavaParser.TypeListContext) context.getChild(i + 1)).typeType(), Type.class);
            }
        }
        return new ArrayList<>();
    }

    /** 型引数の宣言（{@code <T, U>}）の並び。null なら空。 */
    static List<TypeParameter> typeParameters(AstNode owner, JavaParser.TypeParametersContext parameters) {
        return parameters == null ? new ArrayList<>() : owner.parts(parameters.typeParameter(), TypeParameter.class);
    }

    /** 仮引数の並び（レシーバの宣言 {@code A this} は入らない）。 */
    static List<Parameter> parameters(AstNode owner, JavaParser.FormalParametersContext parameters) {
        List<ParserRuleContext> result = new ArrayList<>();
        if (parameters != null) {
            for (ParseTree child : parameters.children) {
                if (child instanceof JavaParser.FormalParameterContext) {
                    result.add((ParserRuleContext) child);
                } else if (child instanceof JavaParser.FormalParameterListContext) {
                    result.addAll(((JavaParser.FormalParameterListContext) child).formalParameter());
                }
            }
        }
        return owner.parts(result, Parameter.class);
    }

    /** throws の後ろの型を順に。なければ空。 */
    static List<Type> thrown(AstNode owner, JavaParser.QualifiedNameListContext names) {
        return names == null ? new ArrayList<>() : owner.parts(names.qualifiedName(), Type.class);
    }
}
