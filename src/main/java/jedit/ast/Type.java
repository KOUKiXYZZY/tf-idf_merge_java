package jedit.ast;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;

import jedit.JavaSource;
import jedit.parser.JavaParser;

/**
 * 型の記述（{@code int}、{@code List<String>[]}、{@code void}、{@code ? extends T}、throws と catch の型の名前、new の後ろの型の名前）。
 * クラス型・基本型・配列・ワイルドカードを分けず、1 つのクラスで表す。
 */
public final class Type extends AstNode {
    Type(JavaSource source, ParserRuleContext context) {
        super(source, context);
    }

    /**
     * 型引数、[]、アノテーションを除いた名前を . でつないだもの（{@code java.util.List<String>[]} なら {@code java.util.List}、
     * {@code Outer<A>.Inner<B>} なら {@code Outer.Inner}）。基本型はそのキーワード、void は {@code void}、ワイルドカードは {@code ?}。
     */
    public String name() {
        if (isVoid()) {
            return "void";
        }
        if (isWildcard()) {
            return "?";
        }
        return AstParts.name(core(), false);
    }

    /** この型に直接書かれた型引数を、書かれた順に（{@code Outer<A>.Inner<B>} なら A、B）。{@code <>} なら空。 */
    public List<Type> typeArguments() {
        ParserRuleContext core = core();
        List<JavaParser.TypeArgumentContext> arguments = new ArrayList<>();
        if (core instanceof JavaParser.TypeTypeContext) {
            core = AstParts.classType((JavaParser.TypeTypeContext) core);
        }
        if (core instanceof JavaParser.ClassTypeContext) {
            for (JavaParser.TypeArgumentsContext a : ((JavaParser.ClassTypeContext) core).typeArguments()) {
                arguments.addAll(a.typeArgument());
            }
        } else if (core instanceof JavaParser.CreatedNameContext) {
            for (JavaParser.TypeArgumentsOrDiamondContext a : ((JavaParser.CreatedNameContext) core).typeArgumentsOrDiamond()) {
                if (a.typeArguments() != null) {
                    arguments.addAll(a.typeArguments().typeArgument());
                }
            }
        }
        return parts(arguments, Type.class);
    }

    /** この型の記述の [ の数。 */
    public int arrayDimensions() {
        ParserRuleContext core = core();
        return core instanceof JavaParser.TypeTypeContext ? AstParts.count(core, JavaParser.LBRACK) : 0;
    }

    /** 配列でない基本型か。 */
    public boolean isPrimitive() {
        ParserRuleContext core = core();
        if (core instanceof JavaParser.TypeTypeContext) {
            return ((JavaParser.TypeTypeContext) core).primitiveType() != null && arrayDimensions() == 0;
        }
        return core instanceof JavaParser.CreatedNameContext
                && ((JavaParser.CreatedNameContext) core).primitiveType() != null;
    }

    /** void か。 */
    public boolean isVoid() {
        return context instanceof JavaParser.TypeTypeOrVoidContext
                && ((JavaParser.TypeTypeOrVoidContext) context).VOID() != null;
    }

    /** ワイルドカード（{@code ?}、{@code ? extends T}、{@code ? super T}）か。 */
    public boolean isWildcard() {
        return context instanceof JavaParser.TypeArgumentContext
                && ((JavaParser.TypeArgumentContext) context).QUESTION() != null;
    }

    /** {@code ? super T} の形か。 */
    public boolean hasSuperBound() {
        return isWildcard() && ((JavaParser.TypeArgumentContext) context).SUPER() != null;
    }

    /** ワイルドカードの extends / super の後ろの型。なければ空。 */
    public List<Type> bounds() {
        List<Type> result = new ArrayList<>();
        if (isWildcard()) {
            Type bound = part(((JavaParser.TypeArgumentContext) context).typeType(), Type.class);
            if (bound != null) {
                result.add(bound);
            }
        }
        return result;
    }

    /** この型のノードの中に直接書かれたアノテーション（{@code int @M []} の {@code @M}）。修飾子として読まれたものは含まない。 */
    public List<Annotation> annotations() {
        List<Annotation> result = new ArrayList<>();
        for (AstNode child : children) {
            if (child instanceof Annotation) {
                result.add((Annotation) child);
            }
        }
        return result;
    }

    /**
     * 型の記述そのもののノード。包むだけのノード（void でない typeTypeOrVoid、ワイルドカードでない typeArgument、
     * classOrInterfaceType）は中身を返す。void とワイルドカードは自分自身。
     */
    private ParserRuleContext core() {
        if (context instanceof JavaParser.TypeTypeOrVoidContext) {
            JavaParser.TypeTypeOrVoidContext t = (JavaParser.TypeTypeOrVoidContext) context;
            return t.typeType() != null ? t.typeType() : t;
        }
        if (context instanceof JavaParser.TypeArgumentContext) {
            JavaParser.TypeArgumentContext t = (JavaParser.TypeArgumentContext) context;
            return t.QUESTION() == null ? t.typeType() : t;
        }
        if (context instanceof JavaParser.ClassOrInterfaceTypeContext) {
            return ((JavaParser.ClassOrInterfaceTypeContext) context).classType();
        }
        return context;
    }
}
