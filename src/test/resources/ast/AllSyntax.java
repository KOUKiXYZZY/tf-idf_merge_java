// すべての構文を含むソース（AstTests が読む。コンパイルはされない）。
// 文法の式 14 種類、文 19 種類、宣言の全種類と、構文の木で表せない 6 つの形を含む。Java 21 として正しい形で書く。
package ast;

import java.io.Serializable;
import java.util.*;
import java.util.function.Function;
import static java.lang.Math.max;
import static java.util.Collections.*;
;

/** クラス: 型引数、extends、implements、すべてのメンバーの種類。 */
@SuppressWarnings("unchecked")
public class AllSyntax<T extends Number & Comparable<T>> extends Base implements Greeter, Serializable {
    // フィールド
    private static final long serialVersionUID = 1L;
    protected transient int count = 0, values[] = {1, 2};
    volatile List<? extends Number> numbers;
    Map<String, ? super Integer> map;
    int @Mark [] marked;

    // 初期化子
    static {
        System.out.println("static");
    }

    {
        count++;
    }

    ;

    // コンストラクタ
    public AllSyntax() {
        super(1);
    }

    AllSyntax(int a) {
        this();
    }

    <U> AllSyntax(U u, int b) throws IllegalStateException {
        this(b);
    }

    // メソッド
    @Override
    public String greet() {
        return Greeter.super.greet() + super.toString();
    }

    public static <E> E first(List<E> list, E... rest) {
        return list.isEmpty() ? rest[0] : list.get(0);
    }

    synchronized strictfp double half(final double d) {
        return d / 2;
    }

    int old()[] {
        return new int[] {1};
    }

    void receiver(AllSyntax<T> this, int x) {
    }

    private void throwing() throws java.io.IOException, RuntimeException {
    }

    public <R> R convert(Function<String, R> f) {
        return f.apply(greet());
    }

    public void abstractMethod() {
    }

    // 式 14 種類
    @SuppressWarnings({"unused", "rawtypes"})
    Object expressions(Object o, int[] array, String s) {
        int i = 0;
        i = (i);                                             // Parenthesized
        Object self = this;                                  // This
        Object outerSelf = AllSyntax.this;                   // This（修飾つき）
        String text = "s" + 'c' + 1.5f + 0x1F + true;        // Literal、Binary
        Object nothing = null;                               // Literal
        String block = """
            text block
            """;                                             // Literal（テキストブロック）
        Class<?> c1 = String.class;                          // ClassLiteral
        Class<?> c2 = int.class;
        List<String> list = Collections.<String>emptyList(); // MethodCall（型引数つき）
        int element = array[0];                              // ArrayAccess
        int length = s.length();                             // MethodCall
        int field = this.count;                              // FieldAccess
        int superField = super.base;                         // FieldAccess（super）
        Function<String, Integer> ref = String::length;      // MethodReference
        Function<Integer, int[]> newArray = int[]::new;
        java.util.function.Supplier<List<String>> creator = ArrayList::new;
        int sw = switch (i) {                                // ExpressionSwitch
            case 1 -> 10;
            case 2 -> {
                yield 20;
            }
            default -> 0;
        };
        i++;                                                 // PostIncrementDecrement
        --i;                                                 // UnaryOperator
        boolean not = !(i > 0);
        int neg = -i;
        Object cast = (Object) s;                            // Cast
        Runnable both = (Runnable & Serializable) () -> { };
        Object created = new ArrayList<String>();            // ObjectCreation
        Object inner = new AllSyntax<Integer>().new Inner(); // ObjectCreation（outer.new）
        Object anonymous = new Object() {                    // ObjectCreation（無名クラス）
            int hidden;

            @Override
            public String toString() {
                return "anonymous";
            }
        };
        int[][] matrix = new int[2][];                       // ArrayCreation
        int[] init = new int[] {1, 2, 3};
        i += 2;                                              // Assignment
        i <<= 1;
        int shifted = i << 2 >> 1 >>> 1;                     // Binary
        boolean both2 = i > 0 && i < 10 || i == 5;
        boolean isString = o instanceof String;              // InstanceOf
        if (o instanceof String str && !str.isEmpty()) {     // InstanceOf（パターン）
            length = str.length();
        }
        if (o instanceof final String fs) {
            length = fs.length();
        }
        if (o instanceof Point(int px, int py)) {
            length = px + py;
        }
        int max = i > 0 ? i : -i;                            // Ternary
        Function<Integer, Integer> inc = x -> x + 1;         // Lambda
        Comparator<String> cmp = (a, b) -> a.compareTo(b);
        Function<String, String> typed = (String t) -> t;
        Function<String, String> inferred = (var t) -> t;
        Runnable empty = () -> { };
        return max(length, sw);
    }

    // 文 19 種類
    void statements(Object o, int n, List<String> items) throws Exception {
        { }                                                  // ブロック
        assert n > 0 : "positive";                           // assert
        if (n > 0) {                                         // if
            n--;
        } else if (n < 0) {
            n++;
        } else {
            n = 1;
        }
        for (int i = 0, j = 1; i < n; i++, j++) {            // for
            continue;
        }
        for (String item : items) {                          // for（拡張）
            break;
        }
        for (;;) {
            break;
        }
        while (n > 0) {                                      // while
            n--;
        }
        do {                                                 // do
            n++;
        } while (n < 3);
        try {                                                // try
            n = 1;
        } catch (IllegalStateException | IllegalArgumentException e) {
            n = 2;
        } finally {
            n = 3;
        }
        try (java.io.StringReader r = new java.io.StringReader("x"); java.io.StringReader r2 = r) { // try（資源）
            n = r.read();
        }
        switch (n) {                                         // switch（古い形）
            case 1:
            case 2:
                n = 3;
                break;
            default:
                n = 4;
        }
        switch (o) {                                         // switch（古い形のパターン）
            case String s:
                n = s.length();
                break;
            default:
                break;
        }
        switch (o) {                                         // switch（-> の形）
            case null, default -> n = 0;
        }
        switch (o) {
            case Integer k when k > 0 -> n = k;
            case Point(int x, int y) -> n = x + y;
            default -> {
                n = -1;
            }
        }
        synchronized (this) {                                // synchronized
            n = 5;
        }
        ;                                                    // 空の文
        outer:                                               // ラベル
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (j == 1) {
                    continue outer;
                }
                if (j == 2) {
                    break outer;
                }
            }
        }
        final int local = 1, other[] = {2};                  // ローカル変数
        var inferred = "var";
        class LocalClass {                                   // ローカルの型
        }
        record LocalRecord(int a) {
        }
        enum LocalEnum { A, B }
        interface LocalInterface {
        }
        statements(o, n, items);                             // 式の文
        if (n > 10) {
            throw new IllegalStateException();               // throw
        }
        return;                                              // return
    }

    /** 入れ子のクラス。outer.new の相手。 */
    class Inner {
    }

    /** 入れ子の enum、interface、record、@interface。 */
    static enum Nested { X }

    interface NestedInterface {
    }

    record NestedRecord(int a) {
    }

    @interface NestedAnnotation {
    }
}

/** 親クラス。 */
abstract class Base {
    int base;

    Base(int base) {
        this.base = base;
    }

    abstract String greet();
}

/** インターフェース: 定数、default、static、private、型引数つき、抽象のメソッド、入れ子の型。 */
interface Greeter {
    int CONSTANT = 1, ARRAY[] = {1};

    default String greet() {
        return "hello";
    }

    static Greeter create() {
        return null;
    }

    private void helper() {
    }

    <R> R convert(Function<String, R> f);

    public abstract void abstractMethod();

    default void abstractMethod2() {
    }

    class NestedClass {
    }

    ;
}

/** sealed と permits。 */
sealed interface Shape permits Circle, Square {
}

final class Circle implements Shape {
}

non-sealed class Square implements Shape {
}

sealed abstract class Figure permits Dot {
}

final class Dot extends Figure {
}

/** enum: 定数の引数と本体、enum の本体の宣言。 */
enum Color implements Greeter {
    @Deprecated RED(1) {
        @Override
        public String greet() {
            return "red";
        }
    },
    GREEN(2),
    BLUE;

    private final int code;

    Color() {
        this(0);
    }

    Color(int code) {
        this.code = code;
    }

    public <R> R convert(Function<String, R> f) {
        return f.apply(name());
    }

    public void abstractMethod() {
    }
}

/** record: 要素、短いコンストラクタ、ふつうのコンストラクタ、static のフィールド、メソッド。 */
record Point(@Mark int x, int y) implements Serializable {
    static int ORIGIN = 0;

    public Point {
        if (x < 0) {
            throw new IllegalArgumentException();
        }
    }

    Point(int both) {
        this(both, both);
    }

    int sum() {
        return x + y;
    }
}

/** record の可変長の要素。 */
record Names(String... names) {
}

/** @interface: 要素、既定値、定数、入れ子の型。 */
@java.lang.annotation.Target({java.lang.annotation.ElementType.TYPE_USE, java.lang.annotation.ElementType.PARAMETER,
        java.lang.annotation.ElementType.RECORD_COMPONENT})
@interface Mark {
    String value() default "x";

    int[] numbers() default {1, 2};

    Deprecated deprecated() default @Deprecated;

    int LIMIT = 10;

    enum Level { LOW, HIGH }

    ;
}
