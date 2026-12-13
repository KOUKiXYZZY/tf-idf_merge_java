package jedit.symbols;

/** シンボル表の読み書きに失敗したときに投げる。 */
public class SymbolDbException extends RuntimeException {
    public SymbolDbException(String message, Throwable cause) {
        super(message, cause);
    }
}
