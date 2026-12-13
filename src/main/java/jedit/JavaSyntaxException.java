package jedit;

/** 入力の Java ソースに構文エラーがあるときに投げる。メッセージは「行:列 内容」。 */
public class JavaSyntaxException extends RuntimeException {
    public JavaSyntaxException(String message) {
        super(message);
    }
}
