package jedit.resolve;

import jedit.Compat;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 型。シンボル表の書式の文字列（java.util.List<java.lang.String>、int[] など）と相互に変換できる。
 * 不明な型は UNKNOWN で表し、型引数の中に入ることもある（文字列では ? と表示する）。
 */
public interface JavaType {

    JavaType UNKNOWN = new Unknown();
    JavaType NULL = new Null();
    ClassType OBJECT = new ClassType("java.lang.Object", Compat.listOf());
    ClassType STRING = new ClassType("java.lang.String", Compat.listOf());
    Primitive INT = new Primitive("int");
    Primitive LONG = new Primitive("long");
    Primitive FLOAT = new Primitive("float");
    Primitive DOUBLE = new Primitive("double");
    Primitive BOOLEAN = new Primitive("boolean");
    Primitive CHAR = new Primitive("char");
    Primitive VOID = new Primitive("void");

    Set<String> PRIMITIVE_NAMES = Compat.setOf("boolean", "byte", "short", "int", "long", "char", "float", "double", "void");

    /** プリミティブ型と void。 */
    @lombok.Value
    static class Primitive implements JavaType {
        String name;

        @Override
        public String toString() {
            return name;
        }
    }

    /** クラスやインターフェースの型。args が空なら、型引数のない型か raw 型。 */
    @lombok.Value
    static class ClassType implements JavaType {
        String fqn;
        List<JavaType> args;

        @Override
        public String toString() {
            if (args.isEmpty()) {
                return fqn;
            }
            List<String> parts = new ArrayList<>();
            for (JavaType a : args) {
                parts.add(a.toString());
            }
            return fqn + "<" + String.join(", ", parts) + ">";
        }
    }

    @lombok.Value
    static class ArrayType implements JavaType {
        JavaType component;

        @Override
        public String toString() {
            return component + "[]";
        }
    }

    /** 型変数（T など）。 */
    @lombok.Value
    static class TypeVar implements JavaType {
        String name;

        @Override
        public String toString() {
            return name;
        }
    }

    /** ワイルドカード。kind は ""（?）、"extends"、"super"。 */
    @lombok.Value
    static class Wildcard implements JavaType {
        String kind;
        JavaType bound;

        @Override
        public String toString() {
            return kind.isEmpty() ? "?" : "? " + kind + " " + bound;
        }
    }

    /** null リテラルの型。 */
    static final class Null implements JavaType {
        public Null() {
        }

        @Override
        public String toString() {
            return "null";
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Null;
        }

        @Override
        public int hashCode() {
            return 0;
        }
    }

    static final class Unknown implements JavaType {
        public Unknown() {
        }

        @Override
        public String toString() {
            return "?";
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Unknown;
        }

        @Override
        public int hashCode() {
            return 0;
        }
    }

    /** ラムダ式またはメソッド参照。arity は仮引数の個数（メソッド参照など分からないときは -1）。内部用。 */
    @lombok.Value
    static class Lambda implements JavaType {
        int arity;
    }

    /** 式が型そのものを指している（static メンバーへのアクセスの左側）。内部用。 */
    @lombok.Value
    static class TypeRef implements JavaType {
        String fqn;
    }

    /** 式がパッケージ、または解決できない名前を指している。内部用。 */
    @lombok.Value
    static class PackageRef implements JavaType {
        String name;
    }

    /** 不明な部分を含まなければ true。 */
    default boolean isKnown() {
        if (this instanceof Unknown || this instanceof TypeRef || this instanceof PackageRef
                || this instanceof Lambda) {
            return false;
        }
        if (this instanceof ClassType) {
            ClassType c = (ClassType) this;
            return c.args().stream().allMatch(JavaType::isKnown);
        }
        if (this instanceof ArrayType) {
            ArrayType a = (ArrayType) this;
            return a.component().isKnown();
        }
        if (this instanceof Wildcard) {
            Wildcard w = (Wildcard) this;
            return w.bound() == null || w.bound().isKnown();
        }
        return true;
    }

    /** 型引数を落とした形（消去）。型変数は bounds にあればその境界、なければ Object。 */
    default JavaType erasure(Map<String, JavaType> bounds) {
        if (this instanceof ClassType) {
            ClassType c = (ClassType) this;
            return c.args().isEmpty() ? c : new ClassType(c.fqn(), Compat.listOf());
        }
        if (this instanceof ArrayType) {
            ArrayType a = (ArrayType) this;
            return new ArrayType(a.component().erasure(bounds));
        }
        if (this instanceof TypeVar) {
            TypeVar v = (TypeVar) this;
            JavaType bound = bounds.get(v.name());
            if (bound == null || bound instanceof TypeVar) {
                return OBJECT;
            }
            return bound.erasure(bounds);
        }
        if (this instanceof Wildcard) {
            Wildcard w = (Wildcard) this;
            return w.kind().equals("extends") ? w.bound().erasure(bounds) : OBJECT;
        }
        return this;
    }

    /** 型変数を置き換える。map にない型変数はそのまま残す。 */
    default JavaType substitute(Map<String, JavaType> map) {
        if (map.isEmpty()) {
            return this;
        }
        if (this instanceof TypeVar) {
            TypeVar v = (TypeVar) this;
            JavaType replacement = map.get(v.name());
            return replacement != null ? replacement : this;
        }
        if (this instanceof ClassType) {
            ClassType c = (ClassType) this;
            if (c.args().isEmpty()) {
                return c;
            }
            List<JavaType> args = new ArrayList<>();
            for (JavaType a : c.args()) {
                args.add(a.substitute(map));
            }
            return new ClassType(c.fqn(), args);
        }
        if (this instanceof ArrayType) {
            ArrayType a = (ArrayType) this;
            return new ArrayType(a.component().substitute(map));
        }
        if (this instanceof Wildcard && ((Wildcard) this).bound() != null) {
            JavaType bound = ((Wildcard) this).bound().substitute(map);
            // ? extends (? extends X) のような入れ子は外側だけにする
            if (bound instanceof Wildcard) {
                Wildcard inner = (Wildcard) bound;
                return inner.kind().isEmpty() ? new Wildcard("", null) : inner;
            }
            return new Wildcard(((Wildcard) this).kind(), bound);
        }
        return this;
    }

    /** メンバーの型として読むときの形: ワイルドカードは上限に直す。 */
    default JavaType upperBound() {
        if (this instanceof Wildcard) {
            Wildcard w = (Wildcard) this;
            return w.kind().equals("extends") ? w.bound().upperBound() : OBJECT;
        }
        return this;
    }

    /**
     * シンボル表の書式の文字列を読む。
     *
     * @param typeVars 型変数として読む名前
     */
    static JavaType parse(String text, Set<String> typeVars) {
        if (text == null) {
            return UNKNOWN;
        }
        Parser p = new Parser(text, typeVars);
        JavaType t = p.type();
        return t;
    }

    /** 文字列の型を読む小さな再帰下降パーサ。 */
    final class Parser {
        private final String s;
        private final Set<String> typeVars;
        private int pos;

        Parser(String s, Set<String> typeVars) {
            this.s = s;
            this.typeVars = typeVars;
        }

        JavaType type() {
            skipSpaces();
            if (peek() == '?') {
                pos++;
                skipSpaces();
                if (s.startsWith("extends ", pos)) {
                    pos += "extends ".length();
                    return new Wildcard("extends", type());
                }
                if (s.startsWith("super ", pos)) {
                    pos += "super ".length();
                    return new Wildcard("super", type());
                }
                return new Wildcard("", null);
            }
            int start = pos;
            while (pos < s.length() && "<>,[]& ".indexOf(s.charAt(pos)) < 0) {
                pos++;
            }
            String name = s.substring(start, pos);
            JavaType base;
            if (name.isEmpty()) {
                return UNKNOWN;
            } else if (PRIMITIVE_NAMES.contains(name)) {
                base = new Primitive(name);
            } else if (typeVars.contains(name)) {
                base = new TypeVar(name);
            } else {
                List<JavaType> args = new ArrayList<>();
                if (peek() == '<') {
                    pos++;
                    while (true) {
                        args.add(type());
                        skipSpaces();
                        if (peek() == ',') {
                            pos++;
                        } else {
                            break;
                        }
                    }
                    if (peek() == '>') {
                        pos++;
                    }
                }
                base = new ClassType(name, args);
            }
            while (s.startsWith("[]", pos)) {
                pos += 2;
                base = new ArrayType(base);
            }
            // 交差型（A & B）は最初の型で代表させる
            skipSpaces();
            while (peek() == '&') {
                pos++;
                type();
                skipSpaces();
            }
            return base;
        }

        private char peek() {
            return pos < s.length() ? s.charAt(pos) : '\0';
        }

        private void skipSpaces() {
            while (pos < s.length() && s.charAt(pos) == ' ') {
                pos++;
            }
        }
    }
}
