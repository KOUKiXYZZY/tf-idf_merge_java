package jmerge.review;

import jedit.Compat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.Token;

import jedit.JavaSource;
import jedit.parser.JavaLexer;
import jmerge.Options;
import jmerge.diff.Member;
import jmerge.diff.MemberDiff;

/**
 * TF-IDF とコサイン類似度。
 * 語は Java の字句（識別子、予約語、リテラル、演算子）。かっこ・セミコロン・カンマ・ピリオドは語にしない。
 * 文書は left と right のメンバー 1 つずつ。idf = ln((1 + 文書数) / (1 + その語を含む文書数)) + 1。
 */
public final class Similarity {
    private static final Set<String> SEPARATORS = Compat.setOf("(", ")", "{", "}", "[", "]", ";", ",", ".");

    private final Map<String, Integer> documentsWith = new HashMap<>();
    private final int documents;
    private final boolean comments;

    private Similarity(List<String> texts, boolean comments) {
        this.comments = comments;
        this.documents = texts.size();
        for (String text : texts) {
            for (String term : new HashSet<>(terms(text))) {
                documentsWith.merge(term, 1, Integer::sum);
            }
        }
    }

    public static Similarity tfidf(JavaSource left, JavaSource right) {
        return tfidf(left, right, Options.defaults());
    }

    public static Similarity tfidf(JavaSource left, JavaSource right, Options options) {
        return tfidf(Compat.listOf(left, right), options);
    }

    /** 文書を、渡したソース全部のメンバーにする（複数のファイルをまとめて調べるとき）。 */
    public static Similarity tfidf(List<JavaSource> sources, Options options) {
        List<String> texts = new ArrayList<>();
        for (JavaSource source : sources) {
            for (Member m : Member.collect(MemberDiff.parse(source.text()))) {
                texts.add(m.declaration.text());
            }
        }
        return new Similarity(texts, options.comments);
    }

    /** 語の重み。珍しい語ほど大きい。どの文書にもない語がいちばん大きい。 */
    public double idf(String term) {
        return Math.log((1.0 + documents) / (1.0 + documentsWith.getOrDefault(term, 0))) + 1;
    }

    /** 2 つの記述の類似度。0（共通の語がない）から 1（語の構成が同じ）。どちらかに語がなければ 0。 */
    public double score(String a, String b) {
        Map<String, Integer> ta = count(terms(a));
        Map<String, Integer> tb = count(terms(b));
        if (ta.isEmpty() || tb.isEmpty()) {
            return 0.0;
        }
        if (ta.equals(tb)) {
            return 1.0;
        }
        double dot = 0;
        double na = 0;
        double nb = 0;
        for (Map.Entry<String, Integer> e : ta.entrySet()) {
            double w = e.getValue() * idf(e.getKey());
            na += w * w;
            Integer other = tb.get(e.getKey());
            if (other != null) {
                dot += w * other * idf(e.getKey());
            }
        }
        for (Map.Entry<String, Integer> e : tb.entrySet()) {
            double w = e.getValue() * idf(e.getKey());
            nb += w * w;
        }
        return Math.min(1.0, dot / (Math.sqrt(na) * Math.sqrt(nb)));
    }

    public double score(List<String> a, List<String> b) {
        return score(String.join("\n", a), String.join("\n", b));
    }

    /** 記述を語に分ける。 */
    public List<String> terms(String text) {
        JavaLexer lexer = new JavaLexer(CharStreams.fromString(text));
        lexer.removeErrorListeners();
        List<String> result = new ArrayList<>();
        for (Token t : lexer.getAllTokens()) {
            String s = t.getText();
            if (t.getChannel() == Token.DEFAULT_CHANNEL) {
                if (!SEPARATORS.contains(s)) {
                    result.add(s);
                }
            } else if (comments && (s.startsWith("//") || s.startsWith("/*"))) {
                for (String word : s.split("[^\\p{L}\\p{N}_]+")) {
                    if (!word.isEmpty()) {
                        result.add(word);
                    }
                }
            }
        }
        return result;
    }

    private static Map<String, Integer> count(List<String> terms) {
        Map<String, Integer> counts = new HashMap<>();
        for (String term : terms) {
            counts.merge(term, 1, Integer::sum);
        }
        return counts;
    }
}
