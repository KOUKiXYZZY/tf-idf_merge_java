package jedit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Java 8 でコンパイルできるようにするための、Java 9 以降の API の代わり。
 * （List.of、String.strip、Files.readString など。このライブラリの中で使うためのもの。）
 */
public final class Compat {
    private Compat() {
    }

    /** List.of の代わり。変更できないリスト。 */
    @SafeVarargs
    public static <T> List<T> listOf(T... items) {
        if (items.length == 0) {
            return Collections.emptyList();
        }
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(items)));
    }

    /** List.copyOf の代わり。変更できない写し。 */
    public static <T> List<T> copyOf(Collection<? extends T> items) {
        return Collections.unmodifiableList(new ArrayList<>(items));
    }

    /** Set.of の代わり。変更できない集合（渡した順を保つ）。 */
    @SafeVarargs
    public static <T> Set<T> setOf(T... items) {
        return Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(items)));
    }

    /** Map.of の代わり。キー、値、キー、値…の順に渡す。変更できないマップ（渡した順を保つ）。 */
    @SuppressWarnings("unchecked")
    public static <K, V> Map<K, V> mapOf(Object... keysAndValues) {
        if (keysAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("keys and values must come in pairs");
        }
        Map<K, V> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((K) keysAndValues[i], (V) keysAndValues[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }

    /** String.strip の代わり。前後の空白（Character.isWhitespace）を取り除く。 */
    public static String strip(String s) {
        return stripTrailing(stripLeading(s));
    }

    /** String.stripLeading の代わり。 */
    public static String stripLeading(String s) {
        int from = 0;
        while (from < s.length() && Character.isWhitespace(s.charAt(from))) {
            from++;
        }
        return s.substring(from);
    }

    /** String.stripTrailing の代わり。 */
    public static String stripTrailing(String s) {
        int to = s.length();
        while (to > 0 && Character.isWhitespace(s.charAt(to - 1))) {
            to--;
        }
        return s.substring(0, to);
    }

    /** String.isBlank の代わり。空か、空白だけか。 */
    public static boolean isBlank(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isWhitespace(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** String.lines の代わり。行に分ける（行末の改行は含めない。最後の空の行は出さない）。 */
    public static java.util.stream.Stream<String> lines(String s) {
        List<String> lines = new ArrayList<>(Arrays.asList(s.split("\\R", -1)));
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1);
        }
        return lines.stream();
    }

    /** String.indent の代わり（n は 0 以上）。各行の頭に空白を n 個足し、行末を \\n にそろえる。 */
    public static String indent(String s, int n) {
        if (s.isEmpty()) {
            return "";
        }
        String spaces = repeat(" ", n);
        StringBuilder sb = new StringBuilder();
        lines(s).forEach(line -> sb.append(spaces).append(line).append('\n'));
        return sb.toString();
    }

    /**
     * String.stripIndent の代わり。テキストブロックと同じ決まりで、共通の字下げと行末の空白を取り除く。
     * 字下げは、空白だけでない行と最後の行（空白だけでも）のうち、いちばん浅いものに合わせる。
     */
    public static String stripIndent(String s) {
        if (s.isEmpty()) {
            return "";
        }
        String[] lines = s.split("\\R", -1);
        int min = Integer.MAX_VALUE;
        for (int i = 0; i < lines.length; i++) {
            if (!isBlank(lines[i]) || i == lines.length - 1) {
                min = Math.min(min, lines[i].length() - stripLeading(lines[i]).length());
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(stripTrailing(isBlank(lines[i]) ? "" : lines[i].substring(Math.min(min, lines[i].length()))));
        }
        return sb.toString();
    }

    /** String.repeat の代わり。 */
    public static String repeat(String s, int count) {
        StringBuilder sb = new StringBuilder(s.length() * Math.max(count, 0));
        for (int i = 0; i < count; i++) {
            sb.append(s);
        }
        return sb.toString();
    }

    /** Files.readString の代わり（UTF-8）。 */
    public static String readString(Path path) throws IOException {
        return readString(path, StandardCharsets.UTF_8);
    }

    /** Files.readString の代わり。読めないバイトがあれば CharacterCodingException。 */
    public static String readString(Path path, Charset charset) throws IOException {
        // Files.readString と同じく、その文字コードとして読めないバイトがあれば例外にする
        return charset.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(path))).toString();
    }

    /** Files.writeString の代わり（UTF-8）。 */
    public static Path writeString(Path path, CharSequence text, OpenOption... options) throws IOException {
        return writeString(path, text, StandardCharsets.UTF_8, options);
    }

    /** Files.writeString の代わり。 */
    public static Path writeString(Path path, CharSequence text, Charset charset, OpenOption... options) throws IOException {
        return Files.write(path, text.toString().getBytes(charset), options);
    }

    /** new PrintStream(out, true, StandardCharsets.UTF_8) の代わり。UTF-8 で書き出す PrintStream。 */
    public static java.io.PrintStream utf8(java.io.OutputStream out) {
        try {
            return new java.io.PrintStream(out, true, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e); // UTF-8 は必ずある
        }
    }

    /** InputStream.readAllBytes の代わり。 */
    public static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) >= 0) {
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
}
