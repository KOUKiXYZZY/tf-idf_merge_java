package sample;

import java.util.List;

/**
 * 書き換えのサンプル入力。
 * コメントや独特の空白が、書き換え後も残ることを確かめる。
 */
public class Calc {

    private int   total = 0;   // 桁をそろえた空白

    /** 2 つの値を足す。 */
    public int calc(int a, int b) {
        // 途中のコメント
        int result = a + b;
        total += result;
        return result;
    }

    public int twice(int x) { return calc(x, x); }

    public int sum(List<Integer> values) {
        int s = 0;
        for (int v : values) {
            s = calc( s,   v );   /* 空白の多い呼び出し */
        }
        return calc(calc(s, 1),
                    2);
    }

    void reset() {}
}
