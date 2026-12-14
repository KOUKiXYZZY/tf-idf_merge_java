package jedit;

/**
 * メンバーの宣言 1 つ分の範囲: 空行を挟まずに直前に続くコメント・Javadoc・アノテーション・修飾子から、
 * 本体の } または ; まで。
 *
 * @param text       記述。1 行目は行頭から、2 行目以降は 1 行目からの字下げで表す。改行は \n
 * @param firstLine  ファイルでの最初の行（1 始まり）
 * @param lastLine   ファイルでの最後の行
 * @param indent     1 行目の字下げ
 * @param indentUnit 字下げ 1 段ぶんの文字列
 */
@lombok.Value
public class Declaration {
    String text;
    int firstLine;
    int lastLine;
    String indent;
    String indentUnit;
}
