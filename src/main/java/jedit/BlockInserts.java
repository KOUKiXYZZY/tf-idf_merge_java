package jedit;

import java.util.List;

import org.antlr.v4.runtime.Token;

import jedit.parser.JavaLexer;
import jedit.parser.JavaParser;

/**
 * 内部用。ブロック（{@code { ... }}）の先頭・末尾への文の挿入。メソッドの本体（MethodEdit）と、
 * ほかのブロック（Block）で共有する。改行コードとインデントは元のソースに合わせる。
 */
public final class BlockInserts {
    private BlockInserts() {
    }

    /** 内部用。body の先頭に startStatements を、末尾に endStatements を、書いた順に入れる。 */
    public static void apply(JavaSource source, Rewriter rw, JavaParser.BlockContext body,
                             List<String> startStatements, List<String> endStatements) {
        Layout layout = source.layout;
        String nl = layout.newline;
        int lbrace = body.getStart().getTokenIndex();
        int rbrace = body.getStop().getTokenIndex();
        List<JavaParser.BlockStatementContext> statements = body.blockStatement();

        if (statements.isEmpty()) {
            String base = layout.lineIndent(body.getStart());
            String indent = base + layout.indentUnit(base);
            StringBuilder sb = new StringBuilder();
            for (String s : startStatements) {
                sb.append(nl).append(indent).append(layout.reindent(s, indent));
            }
            for (String s : endStatements) {
                sb.append(nl).append(indent).append(layout.reindent(s, indent));
            }
            String inner = layout.hiddenBefore(rbrace);
            if (inner.indexOf('\n') < 0) {
                // { と } が同じ行にある: } を新しい行に置く
                sb.append(nl).append(base);
                if (Compat.isBlank(inner) && rbrace > lbrace + 1) {
                    rw.delete(lbrace + 1, rbrace - 1);
                }
            }
            rw.insertAfter(lbrace, sb.toString());
            return;
        }

        if (!startStatements.isEmpty()) {
            Token first = statements.get(0).getStart();
            String lead = layout.hiddenBefore(first.getTokenIndex());
            StringBuilder sb = new StringBuilder();
            if (lead.indexOf('\n') >= 0) {
                String indent = lead.substring(lead.lastIndexOf('\n') + 1);
                for (String s : startStatements) {
                    sb.append(layout.reindent(s, indent)).append(nl).append(indent);
                }
            } else {
                for (String s : startStatements) {
                    sb.append(Compat.strip(s)).append(' ');
                }
            }
            rw.insertBefore(first, sb.toString());
        }

        if (!endStatements.isEmpty()) {
            Token lastStart = statements.get(statements.size() - 1).getStart();
            Token lastStop = statements.get(statements.size() - 1).getStop();
            Token beforeBrace = source.tokens.get(rbrace - 1);
            boolean braceOnOwnLine = beforeBrace.getType() == JavaLexer.WS
                    && beforeBrace.getText().indexOf('\n') >= 0;
            StringBuilder sb = new StringBuilder();
            if (braceOnOwnLine) {
                String lead = layout.hiddenBefore(lastStart.getTokenIndex());
                String indent = lead.indexOf('\n') >= 0
                        ? lead.substring(lead.lastIndexOf('\n') + 1)
                        : layout.lineIndent(lastStart);
                for (String s : endStatements) {
                    sb.append(nl).append(indent).append(layout.reindent(s, indent));
                }
                // 最後の文の行末コメントの後ろ、} の行の直前に入れる
                rw.insertBefore(rbrace - 1, sb.toString());
            } else {
                for (String s : endStatements) {
                    sb.append(' ').append(Compat.strip(s));
                }
                rw.insertAfter(lastStop, sb.toString());
            }
        }
    }
}
