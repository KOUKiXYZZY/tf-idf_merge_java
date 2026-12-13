package jedit;

/** 書き換えた結果が Java として構文エラーになるときに投げる。 */
public class RewriteException extends RuntimeException {
    public RewriteException(String message, Throwable cause) {
        super(message, cause);
    }
}
