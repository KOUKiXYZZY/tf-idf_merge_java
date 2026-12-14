package jedit.symbols;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;

import jedit.parser.JavaParser;

/** パース木から、宣言の形（仮引数、修飾子、型引数）を取り出す小さな道具。 */
public final class SourceShapes {
    private SourceShapes() {
    }

    /** 仮引数 1 つ。 */
    public static final class Parameter {
        private final String name;
        private final RawType type;
        private final boolean varargs;

        public Parameter(String name, RawType type, boolean varargs) {
            this.name = name;
            this.type = type;
            this.varargs = varargs;
        }

        public String name() {
            return name;
        }

        public RawType type() {
            return type;
        }

        public boolean varargs() {
            return varargs;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Parameter)) {
                return false;
            }
            Parameter other = (Parameter) o;
            return java.util.Objects.equals(name, other.name)
                    && java.util.Objects.equals(type, other.type)
                    && varargs == other.varargs;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(name, type, varargs);
        }

        @Override
        public String toString() {
            return "Parameter[name=" + name + ", type=" + type + ", varargs=" + varargs + "]";
        }
    }

    /** 型引数の宣言 1 つ。 */
    public static final class TypeParameter {
        private final String name;
        private final List<RawType> bounds;

        public TypeParameter(String name, List<RawType> bounds) {
            this.name = name;
            this.bounds = bounds;
        }

        public String name() {
            return name;
        }

        public List<RawType> bounds() {
            return bounds;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof TypeParameter)) {
                return false;
            }
            TypeParameter other = (TypeParameter) o;
            return java.util.Objects.equals(name, other.name)
                    && java.util.Objects.equals(bounds, other.bounds);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(name, bounds);
        }

        @Override
        public String toString() {
            return "TypeParameter[name=" + name + ", bounds=" + bounds + "]";
        }
    }

    /** 仮引数を出現順に返す。レシーバ引数（Foo this）は含めない。 */
    public static List<Parameter> parameters(JavaParser.FormalParametersContext ctx) {
        List<Parameter> list = new ArrayList<>();
        for (ParseTree child : ctx.children) {
            if (child instanceof JavaParser.FormalParameterContext) {
                JavaParser.FormalParameterContext p = (JavaParser.FormalParameterContext) child;
                list.add(parameter(p));
            } else if (child instanceof JavaParser.FormalParameterListContext) {
                JavaParser.FormalParameterListContext l = (JavaParser.FormalParameterListContext) child;
                for (JavaParser.FormalParameterContext p : l.formalParameter()) {
                    list.add(parameter(p));
                }
            }
        }
        return list;
    }

    public static Parameter parameter(JavaParser.FormalParameterContext p) {
        boolean varargs = p.ELLIPSIS() != null;
        JavaParser.VariableDeclaratorIdContext id = p.variableDeclaratorId();
        RawType type = RawType.of(p.typeType()).withExtraDims(RawType.countBrackets(id) + (varargs ? 1 : 0));
        return new Parameter(id.identifier().getText(), type, varargs);
    }

    public static List<TypeParameter> typeParameters(JavaParser.TypeParametersContext ctx) {
        List<TypeParameter> list = new ArrayList<>();
        if (ctx == null) {
            return list;
        }
        for (JavaParser.TypeParameterContext p : ctx.typeParameter()) {
            List<RawType> bounds = new ArrayList<>();
            if (p.typeBound() != null) {
                for (JavaParser.TypeTypeContext t : p.typeBound().typeType()) {
                    bounds.add(RawType.of(t));
                }
            }
            list.add(new TypeParameter(p.identifier().getText(), bounds));
        }
        return list;
    }

    /** 修飾子のノードの並びから、キーワードだけを集める（アノテーションは除く）。 */
    public static Set<String> modifiers(List<? extends ParserRuleContext> modifierNodes) {
        Set<String> set = new LinkedHashSet<>();
        for (ParserRuleContext m : modifierNodes) {
            String text = m.getText();
            if (!text.startsWith("@")) {
                set.add(text);
            }
        }
        return set;
    }

    /** ノードの直下で、指定したキーワードの次にある typeList を返す。なければ null。 */
    public static JavaParser.TypeListContext typeListAfter(ParserRuleContext ctx, int tokenType) {
        int lastKeyword = -1;
        for (ParseTree child : ctx.children) {
            if (child instanceof TerminalNode) {
                TerminalNode t = (TerminalNode) child;
                int type = t.getSymbol().getType();
                if (type == JavaParser.EXTENDS || type == JavaParser.IMPLEMENTS || type == JavaParser.PERMITS) {
                    lastKeyword = type;
                }
            } else if (child instanceof JavaParser.TypeListContext && lastKeyword == tokenType) {
                return (JavaParser.TypeListContext) child;
            }
        }
        return null;
    }

    public static String access(Set<String> mods) {
        if (mods.contains("public")) {
            return "public";
        }
        if (mods.contains("protected")) {
            return "protected";
        }
        if (mods.contains("private")) {
            return "private";
        }
        return "package-private";
    }
}
