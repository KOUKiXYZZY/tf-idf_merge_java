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
    static final class Primitive implements JavaType {
        private final String name;

        public Primitive(String name) {
            this.name = name;
        }

        public String name() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Primitive)) {
                return false;
            }
            Primitive other = (Primitive) o;
            return java.util.Objects.equals(name, other.name);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(name);
        }
    }

    /** クラスやインターフェースの型。args が空なら、型引数のない型か raw 型。 */
    static final class ClassType implements JavaType {
        private final String fqn;
        private final List<JavaType> args;

        public ClassType(String fqn, List<JavaType> args) {
            this.fqn = fqn;
            this.args = args;
        }

        public String fqn() {
            return fqn;
        }

        public List<JavaType> args() {
            return args;
        }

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

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ClassType)) {
                return false;
            }
            ClassType other = (ClassType) o;
            return java.util.Objects.equals(fqn, other.fqn)
                    && java.util.Objects.equals(args, other.args);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(fqn, args);
        }
    }

    static final class ArrayType implements JavaType {
        private final JavaType component;

        public ArrayType(JavaType component) {
            this.component = component;
        }

        public JavaType component() {
            return component;
        }

        @Override
        public String toString() {
            return component + "[]";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof ArrayType)) {
                return false;
            }
            ArrayType other = (ArrayType) o;
            return java.util.Objects.equals(component, other.component);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(component);
        }
    }

    /** 型変数（T など）。 */
    static final class TypeVar implements JavaType {
        private final String name;

        public TypeVar(String name) {
            this.name = name;
        }

        public String name() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof TypeVar)) {
                return false;
            }
            TypeVar other = (TypeVar) o;
            return java.util.Objects.equals(name, other.name);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(name);
        }
    }

    /** ワイルドカード。kind は ""（?）、"extends"、"super"。 */
    static final class Wildcard implements JavaType {
        private final String kind;
        private final JavaType bound;

        public Wildcard(String kind, JavaType bound) {
            this.kind = kind;
            this.bound = bound;
        }

        public String kind() {
            return kind;
        }

        public JavaType bound() {
            return bound;
        }

        @Override
        public String toString() {
            return kind.isEmpty() ? "?" : "? " + kind + " " + bound;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Wildcard)) {
                return false;
            }
            Wildcard other = (Wildcard) o;
            return java.util.Objects.equals(kind, other.kind)
                    && java.util.Objects.equals(bound, other.bound);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(kind, bound);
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
    static final class Lambda implements JavaType {
        private final int arity;

        public Lambda(int arity) {
            this.arity = arity;
        }

        public int arity() {
            return arity;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Lambda)) {
                return false;
            }
            Lambda other = (Lambda) o;
            return arity == other.arity;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(arity);
        }

        @Override
        public String toString() {
            return "Lambda[arity=" + arity + "]";
        }
    }

    /** 式が型そのものを指している（static メンバーへのアクセスの左側）。内部用。 */
    static final class TypeRef implements JavaType {
        private final String fqn;

        public TypeRef(String fqn) {
            this.fqn = fqn;
        }

        public String fqn() {
            return fqn;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof TypeRef)) {
                return false;
            }
            TypeRef other = (TypeRef) o;
            return java.util.Objects.equals(fqn, other.fqn);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(fqn);
        }

        @Override
        public String toString() {
            return "TypeRef[fqn=" + fqn + "]";
        }
    }

    /** 式がパッケージ、または解決できない名前を指している。内部用。 */
    static final class PackageRef implements JavaType {
        private final String name;

        public PackageRef(String name) {
            this.name = name;
        }

        public String name() {
            return name;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof PackageRef)) {
                return false;
            }
            PackageRef other = (PackageRef) o;
            return java.util.Objects.equals(name, other.name);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(name);
        }

        @Override
        public String toString() {
            return "PackageRef[name=" + name + "]";
        }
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
