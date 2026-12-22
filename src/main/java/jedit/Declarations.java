package jedit;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.Token;

import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;

/** 内部用。メンバーの宣言（メソッド、コンストラクタ、フィールド）に共通の処理。 */
public final class Declarations {
    private Declarations() {
    }

    /** 修飾子とアノテーションを含む、宣言の全体。 */
    static ParserRuleContext whole(ParserRuleContext context) {
        for (ParserRuleContext p = context; p != null; p = p.getParent()) {
            if (p instanceof JavaParser.ClassBodyDeclarationContext
                    || p instanceof JavaParser.InterfaceBodyDeclarationContext) {
                return p;
            }
        }
        return context;
    }

    /** 宣言を、直前の Javadoc ごと削除する。 */
    static void remove(JavaSource source, Rewriter rw, ParserRuleContext context) {
        removeRange(source, rw, whole(context));
    }

    /**
     * 内部用。修飾子を含む宣言の全体 declaration を、直前の Javadoc ごと削除する（remove と同じ消し方）。
     * whole で広げずに、渡されたノードをそのまま宣言の全体として扱う（ローカルの型など、whole では外側まで広がるもの向け）。
     */
    public static void removeRange(JavaSource source, Rewriter rw, ParserRuleContext declaration) {
        rw.delete(removalStart(source, declaration), declaration.getStop().getTokenIndex());
    }

    /** 内部用。removeRange で消す範囲の最初のトークン。直前に「改行を含む空白」があればそれ、なければ宣言の最初のトークン。 */
    public static int removalStart(JavaSource source, ParserRuleContext declaration) {
        int start = declaration.getStart().getTokenIndex();
        int from = start;
        // 直前の隠しトークンのうち、最初の「改行を含む空白」から後ろを一緒に消す
        int first = start;
        while (first > 0 && source.tokens.get(first - 1).getChannel() != Token.DEFAULT_CHANNEL) {
            first--;
        }
        for (int i = first; i < start; i++) {
            Token t = source.tokens.get(i);
            if (t.getType() == JavaLexer.WS && t.getText().indexOf('\n') >= 0) {
                from = i;
                break;
            }
        }
        return from;
    }

    static boolean isType(ParserRuleContext p) {
        return p instanceof JavaParser.ClassDeclarationContext || p instanceof JavaParser.InterfaceDeclarationContext
                || p instanceof JavaParser.EnumDeclarationContext || p instanceof JavaParser.RecordDeclarationContext;
    }

    /** このメンバーを直接囲んでいる型の宣言。無名クラスのメンバーなら null。 */
    static ParserRuleContext enclosingType(ParserRuleContext context) {
        for (ParserRuleContext p = context.getParent(); p != null; p = p.getParent()) {
            if (isType(p)) {
                return p;
            }
            if (p instanceof JavaParser.ClassBodyContext
                    && !(p.getParent() instanceof JavaParser.ClassDeclarationContext)) {
                return null;
            }
        }
        return null;
    }

    static String typeName(ParserRuleContext type) {
        return type.getRuleContext(JavaParser.IdentifierContext.class, 0).getText();
    }

    /** 外側からの名前の並び（Outer.Inner）。 */
    static String path(ParserRuleContext type) {
        List<String> names = new ArrayList<>();
        for (ParserRuleContext p = type; p != null; p = p.getParent()) {
            if (isType(p)) {
                names.add(0, typeName(p));
            }
        }
        return String.join(".", names);
    }

    /**
     * 宣言の記述を、直前に続いているコメントごと取り出し、写し先のインデントと改行コードに直す。
     * rename が null でなければ、そのトークン（コンストラクタの名前）を newName に置き換える。
     */
    static String snippet(JavaSource from, ParserRuleContext context, Token rename, String newName,
                          String indent, String unit, String newline) {
        ParserRuleContext declaration = whole(context);
        int first = firstToken(from, context);
        Token firstToken = from.tokens.get(first);
        int offset = firstToken.getStartIndex();
        String raw = from.originalText().substring(offset, declaration.getStop().getStopIndex() + 1);
        if (rename != null) {
            int at = rename.getStartIndex() - offset;
            raw = raw.substring(0, at) + newName + raw.substring(at + rename.getText().length());
        }

        String sourceIndent = from.layout.lineIndent(firstToken);
        String sourceUnit = from.layout.indentUnit(sourceIndent);
        String[] lines = raw.split("\\R", -1);
        StringBuilder sb = new StringBuilder(lines[0]);
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            sb.append(newline);
            if (Compat.isBlank(line)) {
                continue;
            }
            int end = 0;
            while (end < line.length() && (line.charAt(end) == ' ' || line.charAt(end) == '\t')) {
                end++;
            }
            String lead = line.substring(0, end);
            String relative = lead.startsWith(sourceIndent) ? lead.substring(sourceIndent.length()) : "";
            if (!sourceUnit.equals(unit)) {
                int n = 0;
                while (relative.startsWith(sourceUnit, n * sourceUnit.length())) {
                    n++;
                }
                relative = Compat.repeat(unit, n) + relative.substring(n * sourceUnit.length());
            }
            sb.append(indent).append(relative).append(line, end, line.length());
        }
        return sb.toString();
    }

    /** 宣言の範囲の最初のトークン: 空行を挟まずに直前に続いているコメントがあれば、その先頭。 */
    static int firstToken(JavaSource from, ParserRuleContext context) {
        return firstTokenOf(from, whole(context));
    }

    /** 内部用。修飾子を含む宣言の全体 declaration の範囲の最初のトークン（firstToken と同じ決め方。whole で広げない）。 */
    public static int firstTokenOf(JavaSource from, ParserRuleContext declaration) {
        int first = declaration.getStart().getTokenIndex();
        while (true) {
            int j = first - 1;
            if (j >= 0 && from.tokens.get(j).getType() == JavaLexer.WS) {
                if (count(from.tokens.get(j).getText(), '\n') > 1) {
                    break; // 空行で離れている
                }
                j--;
            }
            if (j < 0 || !isComment(from.tokens.get(j)) || from.detached.test(from.tokens.get(j).getText())) {
                break;
            }
            boolean ownLine = j == 0 || (from.tokens.get(j - 1).getType() == JavaLexer.WS
                    && from.tokens.get(j - 1).getText().indexOf('\n') >= 0);
            if (!ownLine) {
                break; // 前の行の行末コメント
            }
            first = j;
        }
        return first;
    }

    /** 宣言の範囲の記述と場所。 */
    static Declaration describe(JavaSource from, ParserRuleContext context) {
        Token first = from.tokens.get(firstToken(from, context));
        String indent = from.layout.lineIndent(first);
        String unit = from.layout.indentUnit(indent);
        return new Declaration(snippet(from, context, null, null, "", unit, "\n"), first.getLine(),
                whole(context).getStop().getLine(), indent, unit);
    }

    /** 宣言の範囲を code に置き換える。code は 1 行目を行頭、2 行目以降を 1 行目からの字下げで書いたもの。 */
    static void replace(JavaSource source, Rewriter rw, ParserRuleContext context, String code) {
        int first = firstToken(source, context);
        String indent = source.layout.lineIndent(source.tokens.get(first));
        StringBuilder sb = new StringBuilder();
        String[] lines = code.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append(source.layout.newline);
                if (!Compat.isBlank(lines[i])) {
                    sb.append(indent);
                }
            }
            sb.append(lines[i]);
        }
        rw.replace(first, whole(context).getStop().getTokenIndex(), sb.toString());
    }

    /** 宣言の範囲ちょうどを消す。空行で離れた上のコメントは残す。前後が空行なら、空行を 1 つにまとめる。 */
    static void removeExact(JavaSource source, Rewriter rw, ParserRuleContext context) {
        int first = firstToken(source, context);
        int stop = whole(context).getStop().getTokenIndex();
        boolean startsLine = first > 0 && source.tokens.get(first - 1).getType() == JavaLexer.WS
                && source.tokens.get(first - 1).getText().indexOf('\n') >= 0;
        Token following = source.tokens.get(stop + 1);
        boolean endsLine = following.getType() == Token.EOF
                || (following.getType() == JavaLexer.WS && following.getText().indexOf('\n') >= 0);
        if (!startsLine || !endsLine) {
            rw.delete(first, stop);
            return;
        }
        String lead = cutLastLine(source.tokens.get(first - 1).getText());
        int next = stop + 1;
        while (source.tokens.get(next).getChannel() != Token.DEFAULT_CHANNEL) {
            next++;
        }
        boolean blankBelow = count(following.getText(), '\n') > 1 || source.tokens.get(next).getText().equals("}");
        if (lead.indexOf('\n') >= 0 && blankBelow) {
            lead = cutLastLine(lead);
        }
        rw.replace(first - 1, first - 1, lead);
        rw.delete(first, stop);
    }

    private static String cutLastLine(String space) {
        int cut = Math.max(space.lastIndexOf('\n'), 0);
        if (cut > 0 && space.charAt(cut - 1) == '\r') {
            cut--;
        }
        return space.substring(0, cut);
    }

    /** メンバーを囲んでいる型の、外側からの名前の並び。無名クラス・ローカルクラスのメンバーなら null。 */
    static String memberPath(ParserRuleContext member) {
        ParserRuleContext type = enclosingType(member);
        if (type == null) {
            return null;
        }
        for (ParserRuleContext p = type.getParent(); p != null; p = p.getParent()) {
            if (p instanceof JavaParser.BlockContext || (p instanceof JavaParser.ClassBodyContext
                    && !(p.getParent() instanceof JavaParser.ClassDeclarationContext))) {
                return null;
            }
        }
        return path(type);
    }

    static boolean isComment(Token t) {
        return t.getType() == JavaLexer.COMMENT || t.getType() == JavaLexer.LINE_COMMENT;
    }

    static int count(String text, char c) {
        int n = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }
}
