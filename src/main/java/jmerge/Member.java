package jmerge;

import jedit.Compat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.Token;

import jedit.Declaration;
import jedit.FieldEdit;
import jedit.JavaSource;
import jedit.MethodEdit;
import jedit.parser.JavaLexer;

/** ソースから切り出したメンバー 1 つ。 */
final class Member {
    final Kind kind;
    final String classPath;
    final String name;
    final String signature; // メソッドは calc(int)、フィールドは最初の名前
    final List<String> names; // フィールドが宣言している名前（メソッドは空）
    final MethodEdit method;
    final FieldEdit field;
    final Declaration declaration;
    final List<String> lines;
    int ordinal;

    private Member(MethodEdit m) {
        this.kind = m.isConstructor() ? Kind.CONSTRUCTOR : Kind.METHOD;
        this.classPath = m.classPath();
        this.name = m.name();
        this.signature = m.signature();
        this.names = Compat.listOf();
        this.method = m;
        this.field = null;
        this.declaration = m.declaration();
        this.lines = Lines.of(declaration.text());
    }

    private Member(FieldEdit f) {
        this.kind = Kind.FIELD;
        this.classPath = f.classPath();
        this.name = f.names().get(0);
        this.signature = name;
        this.names = f.names();
        this.method = null;
        this.field = f;
        this.declaration = f.declaration();
        this.lines = Lines.of(declaration.text());
    }

    String key() {
        return classPath + "#" + signature;
    }

    /** 名前のあるクラスのメンバーを、ファイルに出てくる順に集める。 */
    static List<Member> collect(JavaSource source) {
        List<Member> all = new ArrayList<>();
        for (MethodEdit m : source.methods()) {
            if (m.classPath() != null) {
                all.add(new Member(m));
            }
        }
        for (MethodEdit m : source.constructors()) {
            if (m.classPath() != null) {
                all.add(new Member(m));
            }
        }
        for (FieldEdit f : source.fields()) {
            if (f.classPath() != null) {
                all.add(new Member(f));
            }
        }
        all.sort(Comparator.comparingInt(m -> m.declaration.firstLine()));
        for (int i = 0; i < all.size(); i++) {
            all.get(i).ordinal = i;
        }
        return all;
    }

    /** 空白・改行・コメントを除いた字句の並び。 */
    static List<String> tokens(String text) {
        JavaLexer lexer = new JavaLexer(CharStreams.fromString(text));
        lexer.removeErrorListeners();
        List<String> result = new ArrayList<>();
        for (Token t : lexer.getAllTokens()) {
            if (t.getChannel() == Token.DEFAULT_CHANNEL) {
                result.add(textBlock(t.getText()));
            }
        }
        return result;
    }

    /** テキストブロックは、内容の外側の字下げを除いたもので比べる（値が同じなら同じ）。 */
    private static String textBlock(String token) {
        if (!token.startsWith("\"\"\"") || !token.endsWith("\"\"\"") || token.length() < 6) {
            return token;
        }
        String body = token.substring(3, token.length() - 3);
        int firstLineEnd = body.indexOf('\n');
        return firstLineEnd < 0 ? token : "\"\"\"\n" + Compat.stripIndent(body.substring(firstLineEnd + 1));
    }
}
