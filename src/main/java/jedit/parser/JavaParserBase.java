package jedit.parser;

import java.util.List;

import org.antlr.v4.runtime.Parser;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.TokenStream;

/**
 * grammar/JavaParser.g4 が superClass として要求する基底クラス。
 * 文法中の意味述語 2 つを実装する。
 */
public abstract class JavaParserBase extends Parser {

    protected JavaParserBase(TokenStream input) {
        super(input);
    }

    /** 次が「識別子 '='」の並びでなければ true。 */
    public boolean IsNotIdentifierAssign() {
        switch (_input.LA(1)) {
            case JavaParser.IDENTIFIER:
            case JavaParser.MODULE:
            case JavaParser.OPEN:
            case JavaParser.REQUIRES:
            case JavaParser.EXPORTS:
            case JavaParser.OPENS:
            case JavaParser.TO:
            case JavaParser.USES:
            case JavaParser.PROVIDES:
            case JavaParser.WHEN:
            case JavaParser.WITH:
            case JavaParser.TRANSITIVE:
            case JavaParser.YIELD:
            case JavaParser.SEALED:
            case JavaParser.PERMITS:
            case JavaParser.RECORD:
            case JavaParser.VAR:
                break;
            default:
                return true;
        }
        return _input.LA(2) != JavaParser.ASSIGN;
    }

    /** レコードの可変長引数（...）は最後の要素にだけ許す。 */
    public boolean DoLastRecordComponent() {
        ParserRuleContext ctx = getContext();
        if (!(ctx instanceof JavaParser.RecordComponentListContext)) {
            return true;
        }
        List<JavaParser.RecordComponentContext> components =
                ((JavaParser.RecordComponentListContext) ctx).recordComponent();
        for (int i = 0; i < components.size() - 1; i++) {
            if (components.get(i).ELLIPSIS() != null) {
                return false;
            }
        }
        return true;
    }
}
