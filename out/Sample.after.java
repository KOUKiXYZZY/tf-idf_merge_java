package kouki.antlrjava8symboltable.sample;

import java.util.List;


enum TestEnum {
    A, B, C
}

public class Sample {

    private int value;
    private List<String> tags;
    public static final String LABEL = "sample";
    private static int counter;

    public Sample(int value, List<String> tags) {
        this.value = value;
        this.tags = tags;
    }

    public int currentValue() {
        return value;
    }

    // English comment Test
    public void setValue(int value, boolean notify) {
        /** Test */
        this.value = value;
        if (notify) {
            counter++;
        }
    }

    // 日本語のコメントテスト
    interface Greeter {
        /**
         * 挨拶を返す
         * @param name
         * @return
         */
        String greet(String title, String name);
    }

    // あるクラスの中で定義されたenum
    enum Color {
        RED, GREEN, BLUE



    }

    public static void main(String[] args) {
        Sample s = new Sample(42, List.of());
        System.out.println(s.currentValue());
    }
}
