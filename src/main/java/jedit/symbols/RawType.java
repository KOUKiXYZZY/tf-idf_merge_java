package jedit.symbols;

import jedit.Compat;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.parser.JavaParser;

/**
 * ソースに書かれたままの型（名前はまだ完全修飾名に直していない）。
 * resolve で、シンボル表の書式の文字列（java.util.List<java.lang.String> など）に直す。
 */
public final class RawType {
    private static final Set<String> KEYWORD_TYPES =
            Compat.setOf("boolean", "byte", "short", "int", "long", "char", "float", "double", "void");

    private final String name;          // 書かれたままの名前（a.b.C）。ワイルドカードでは null
    private final List<RawType> args;   // null: 型引数なし、空: ダイヤモンド（<>）
    private final int dims;
    private final String boundKind;     // ワイルドカードのとき "" / "extends" / "super"、それ以外は null
    private final RawType bound;

    private RawType(String name, List<RawType> args, int dims, String boundKind, RawType bound) {
        this.name = name;
        this.args = args;
        this.dims = dims;
        this.boundKind = boundKind;
        this.bound = bound;
    }

    public static RawType named(String name) {
        return new RawType(name, null, 0, null, null);
    }

    public static RawType of(JavaParser.TypeTypeContext ctx) {
        RawType base = ctx.primitiveType() != null
                ? named(ctx.primitiveType().getText())
                : ofClassType(ctx.classOrInterfaceType().classType());
        return base.withExtraDims(countBrackets(ctx));
    }

    public static RawType of(JavaParser.TypeTypeOrVoidContext ctx) {
        return ctx.typeType() != null ? of(ctx.typeType()) : named("void");
    }

    public static RawType ofClassType(JavaParser.ClassTypeContext ctx) {
        return ofClassType(ctx, ctx.getChildCount());
    }

    /**
     * instanceof の右側が「String s」のように書かれたときの変数名 s。
     * この文法は「String s」を、型名が 2 つ並んだ 1 つの型として読むため、ここで取り出す。なければ null。
     */
    public static String instanceofVariable(JavaParser.TypeTypeContext ctx) {
        if (ctx.classOrInterfaceType() == null || RawType.countBrackets(ctx) > 0) {
            return null;
        }
        JavaParser.ClassTypeContext type = ctx.classOrInterfaceType().classType();
        int n = type.getChildCount();
        if (n >= 2 && type.getChild(n - 1) instanceof JavaParser.TypeIdentifierContext
                && !(type.getChild(n - 2) instanceof TerminalNode)) {
            return type.getChild(n - 1).getText();
        }
        return null;
    }

    /** instanceof の右側の型（変数名が付いていれば、それを除く）。 */
    public static RawType ofInstanceofType(JavaParser.TypeTypeContext ctx) {
        if (instanceofVariable(ctx) == null) {
            return of(ctx);
        }
        JavaParser.ClassTypeContext type = ctx.classOrInterfaceType().classType();
        return ofClassType(type, type.getChildCount() - 1);
    }

    private static RawType ofClassType(JavaParser.ClassTypeContext ctx, int childCount) {
        List<String> names = new ArrayList<>();
        List<RawType> args = null;
        for (ParseTree child : ctx.children.subList(0, childCount)) {
            if (child instanceof JavaParser.PackageNameContext) {
                JavaParser.PackageNameContext pkg = (JavaParser.PackageNameContext) child;
                for (JavaParser.IdentifierContext id : pkg.identifier()) {
                    names.add(id.getText());
                }
                args = null;
            } else if (child instanceof JavaParser.TypeIdentifierContext) {
                JavaParser.TypeIdentifierContext id = (JavaParser.TypeIdentifierContext) child;
                names.add(id.getText());
                args = null; // 型引数は最後の名前のものだけを持つ
            } else if (child instanceof JavaParser.TypeArgumentsContext) {
                JavaParser.TypeArgumentsContext typeArgs = (JavaParser.TypeArgumentsContext) child;
                args = ofTypeArguments(typeArgs);
            }
        }
        return new RawType(String.join(".", names), args, 0, null, null);
    }

    /** new のあとの型名（createdName）。ダイヤモンドは空の型引数になる。 */
    public static RawType ofCreatedName(JavaParser.CreatedNameContext ctx) {
        if (ctx.primitiveType() != null) {
            return named(ctx.primitiveType().getText());
        }
        List<String> names = new ArrayList<>();
        List<RawType> args = null;
        for (ParseTree child : ctx.children) {
            if (child instanceof JavaParser.IdentifierContext) {
                JavaParser.IdentifierContext id = (JavaParser.IdentifierContext) child;
                names.add(id.getText());
                args = null;
            } else if (child instanceof JavaParser.TypeArgumentsOrDiamondContext) {
                JavaParser.TypeArgumentsOrDiamondContext a = (JavaParser.TypeArgumentsOrDiamondContext) child;
                args = a.typeArguments() == null ? Compat.listOf() : ofTypeArguments(a.typeArguments());
            }
        }
        return new RawType(String.join(".", names), args, 0, null, null);
    }

    public static List<RawType> ofTypeArguments(JavaParser.TypeArgumentsContext ctx) {
        List<RawType> list = new ArrayList<>();
        for (JavaParser.TypeArgumentContext arg : ctx.typeArgument()) {
            if (arg.QUESTION() == null) {
                list.add(of(arg.typeType()));
            } else if (arg.typeType() == null) {
                list.add(new RawType(null, null, 0, "", null));
            } else {
                list.add(new RawType(null, null, 0, arg.EXTENDS() != null ? "extends" : "super",
                        of(arg.typeType())));
            }
        }
        return list;
    }

    /** ノードの直下にある '[' の個数（配列の次元）。 */
    public static int countBrackets(ParserRuleContext ctx) {
        int count = 0;
        for (ParseTree child : ctx.children) {
            if (child instanceof TerminalNode && ((TerminalNode) child).getSymbol().getType() == JavaParser.LBRACK) {
                count++;
            }
        }
        return count;
    }

    public RawType withExtraDims(int extra) {
        return extra == 0 ? this : new RawType(name, args, dims + extra, boundKind, bound);
    }

    public RawType withArgs(List<RawType> newArgs) {
        return new RawType(name, newArgs, dims, boundKind, bound);
    }

    public String name() {
        return name;
    }

    /** ダイヤモンド（<>）で書かれていれば true。 */
    public boolean isDiamond() {
        return args != null && args.isEmpty();
    }

    /**
     * シンボル表の書式の文字列に直す。直せない名前は書かれたまま残す。
     *
     * @param enclosing 囲んでいる型の完全修飾名（内側から順）
     * @param typeVars  その場所で見えている型変数の名前
     */
    public String resolve(TypeNames names, List<String> enclosing, Set<String> typeVars) {
        if (boundKind != null) {
            return boundKind.isEmpty() ? "?" : "? " + boundKind + " " + bound.resolve(names, enclosing, typeVars);
        }
        String base;
        if (KEYWORD_TYPES.contains(name)) {
            base = name;
        } else if (name.indexOf('.') < 0 && typeVars.contains(name)) {
            base = name;
        } else {
            String fqn = names.resolve(name, enclosing);
            base = fqn != null ? fqn : name;
        }
        StringBuilder sb = new StringBuilder(base);
        if (args != null && !args.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (RawType arg : args) {
                parts.add(arg.resolve(names, enclosing, typeVars));
            }
            sb.append('<').append(String.join(", ", parts)).append('>');
        }
        sb.append(Compat.repeat("[]", dims));
        return sb.toString();
    }
}
