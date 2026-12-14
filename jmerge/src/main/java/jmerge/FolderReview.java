package jmerge;

import jedit.Compat;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import jedit.JavaSource;

/**
 * 手動でマージしたファイルを置いたフォルダーをまとめて調べる。
 * フォルダーの中の .java それぞれについて、left と right のフォルダーから同じ名前のファイルを探し
 * （同じ名前が複数あれば package が同じもの）、MergeReview にかける。
 * 類似度の語の重み（idf）は、見つかった left と right のファイル全部のメンバーから計算する。
 */
public final class FolderReview {
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");

    /**
     * ファイル 1 つの結果。
     *
     * @param merged  手動でマージしたファイル
     * @param left    対応する left のファイル（見つからなければ null）
     * @param right   対応する right のファイル（見つからなければ null）
     * @param review  調査結果（調べられなかったときは null）
     * @param problem 調べられなかった理由（調べられたときは null）
     */
    public static final class FileReview {
        private final Path merged;
        private final Path left;
        private final Path right;
        private final MergeReview review;
        private final String problem;

        public FileReview(Path merged, Path left, Path right, MergeReview review, String problem) {
            this.merged = merged;
            this.left = left;
            this.right = right;
            this.review = review;
            this.problem = problem;
        }

        public Path merged() {
            return merged;
        }

        public Path left() {
            return left;
        }

        public Path right() {
            return right;
        }

        public MergeReview review() {
            return review;
        }

        public String problem() {
            return problem;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof FileReview)) {
                return false;
            }
            FileReview other = (FileReview) o;
            return java.util.Objects.equals(merged, other.merged)
                    && java.util.Objects.equals(left, other.left)
                    && java.util.Objects.equals(right, other.right)
                    && java.util.Objects.equals(review, other.review)
                    && java.util.Objects.equals(problem, other.problem);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(merged, left, right, review, problem);
        }

        @Override
        public String toString() {
            return "FileReview[merged=" + merged + ", left=" + left + ", right=" + right + ", review=" + review + ", problem=" + problem + "]";
        }
    }

    private static final class Loaded {
        private final Path merged;
        private final Path left;
        private final Path right;
        private final JavaSource leftSource;
        private final JavaSource rightSource;
        private final JavaSource mergedSource;

        Loaded(Path merged, Path left, Path right, JavaSource leftSource, JavaSource rightSource,
                JavaSource mergedSource) {
            this.merged = merged;
            this.left = left;
            this.right = right;
            this.leftSource = leftSource;
            this.rightSource = rightSource;
            this.mergedSource = mergedSource;
        }

        public Path merged() {
            return merged;
        }

        public Path left() {
            return left;
        }

        public Path right() {
            return right;
        }

        public JavaSource leftSource() {
            return leftSource;
        }

        public JavaSource rightSource() {
            return rightSource;
        }

        public JavaSource mergedSource() {
            return mergedSource;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Loaded)) {
                return false;
            }
            Loaded other = (Loaded) o;
            return java.util.Objects.equals(merged, other.merged)
                    && java.util.Objects.equals(left, other.left)
                    && java.util.Objects.equals(right, other.right)
                    && java.util.Objects.equals(leftSource, other.leftSource)
                    && java.util.Objects.equals(rightSource, other.rightSource)
                    && java.util.Objects.equals(mergedSource, other.mergedSource);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(merged, left, right, leftSource, rightSource, mergedSource);
        }

        @Override
        public String toString() {
            return "Loaded[merged=" + merged + ", left=" + left + ", right=" + right + ", leftSource=" + leftSource + ", rightSource=" + rightSource + ", mergedSource=" + mergedSource + "]";
        }
    }

    private final List<FileReview> files = new ArrayList<>();

    private FolderReview(Path leftRoot, Path rightRoot, Path mergedDir, Options options, Charset charset) {
        Path mergedRoot = mergedDir.toAbsolutePath().normalize();
        Map<String, List<Path>> lefts = index(leftRoot, mergedRoot);
        Map<String, List<Path>> rights = index(rightRoot, mergedRoot);
        List<Object> entries = new ArrayList<>(); // Loaded か FileReview（問題あり）
        List<JavaSource> corpus = new ArrayList<>();
        for (Path merged : javaFiles(mergedRoot)) {
            Path left = null;
            Path right = null;
            try {
                String text = read(merged, charset);
                String pkg = packageOf(text);
                String name = merged.getFileName().toString();
                left = pick(lefts.get(name), pkg, charset, "left");
                right = pick(rights.get(name), pkg, charset, "right");
                Loaded loaded = new Loaded(merged, left, right, parse(left, charset), parse(right, charset),
                        JavaSource.parse(text));
                corpus.add(loaded.leftSource());
                corpus.add(loaded.rightSource());
                entries.add(loaded);
            } catch (RuntimeException e) {
                entries.add(new FileReview(merged, left, right, null, e.getMessage()));
            }
        }
        Similarity similarity = Similarity.tfidf(corpus, options);
        for (Object entry : entries) {
            if (entry instanceof Loaded) {
                Loaded l = (Loaded) entry;
                files.add(new FileReview(l.merged(), l.left(), l.right(),
                        MergeReview.of(l.leftSource(), l.rightSource(), l.mergedSource(), options, similarity), null));
            } else {
                files.add((FileReview) entry);
            }
        }
    }

    public static FolderReview of(Path leftRoot, Path rightRoot, Path mergedDir) {
        return new FolderReview(leftRoot, rightRoot, mergedDir, Options.defaults(), StandardCharsets.UTF_8);
    }

    public static FolderReview of(Path leftRoot, Path rightRoot, Path mergedDir, Options options, Charset charset) {
        return new FolderReview(leftRoot, rightRoot, mergedDir, options, charset);
    }

    /** ファイルごとの結果。ファイルのパスの順。 */
    public List<FileReview> files() {
        return Compat.copyOf(files);
    }

    /** 判定ごとの、かたまりの数。 */
    public Map<Choice, Integer> counts() {
        Map<Choice, Integer> counts = new EnumMap<>(Choice.class);
        for (Choice c : Choice.values()) {
            counts.put(c, 0);
        }
        for (FileReview f : files) {
            if (f.review() != null) {
                for (MemberReview m : f.review().members()) {
                    for (HunkChoice h : m.hunks()) {
                        counts.merge(h.choice(), 1, Integer::sum);
                    }
                }
            }
        }
        return counts;
    }

    /** ファイルごとの一覧と、集計。 */
    public String report() {
        StringBuilder sb = new StringBuilder();
        int members = 0;
        int hunks = 0;
        int widened = 0;
        int problems = 0;
        List<String> toLook = new ArrayList<>();
        for (FileReview f : files) {
            sb.append("== ").append(f.merged()).append('\n');
            if (f.left() != null) {
                sb.append("   left:  ").append(f.left()).append('\n');
            }
            if (f.right() != null) {
                sb.append("   right: ").append(f.right()).append('\n');
            }
            if (f.review() == null) {
                problems++;
                sb.append("   調べられない: ").append(f.problem()).append('\n');
                continue;
            }
            String body = f.review().report();
            sb.append(body.isEmpty() ? "   left と right で違いのあるメンバーはない\n" : body);
            for (MemberReview m : f.review().members()) {
                members++;
                for (HunkChoice h : m.hunks()) {
                    hunks++;
                    if (h.widened()) {
                        widened++;
                    }
                    if (h.choice() == Choice.UNCLEAR || h.choice() == Choice.NEITHER || h.widened()) {
                        toLook.add(String.format(Locale.ROOT, "  %s:%d  %s  %s%s  left=%.2f right=%.2f",
                                f.merged().getFileName(), h.mergedLine(), m.key(), h.choice(),
                                h.widened() ? "（範囲を広げて比較）" : "", h.leftScore(), h.rightScore()));
                    }
                }
            }
        }
        Map<Choice, Integer> c = counts();
        sb.append("== 集計\n");
        sb.append("ファイル ").append(files.size()).append("（調べられない ").append(problems).append("）、メンバー ")
                .append(members).append("、かたまり ").append(hunks).append('\n');
        sb.append("LEFT ").append(c.get(Choice.LEFT)).append(" / RIGHT ").append(c.get(Choice.RIGHT))
                .append(" / BOTH ").append(c.get(Choice.BOTH)).append(" / NEITHER ").append(c.get(Choice.NEITHER))
                .append(" / UNCLEAR ").append(c.get(Choice.UNCLEAR)).append("、範囲を広げて比較 ").append(widened)
                .append('\n');
        if (!toLook.isEmpty()) {
            sb.append("人が見る所（NEITHER、UNCLEAR、範囲を広げて比較）:\n");
            toLook.forEach(line -> sb.append(line).append('\n'));
        }
        return sb.toString();
    }

    /** かたまり 1 つを 1 行にした CSV（見出し行つき）。 */
    public String csv() {
        StringBuilder sb = new StringBuilder(
                "file,member,leftLine,rightLine,mergedLine,choice,exact,leftScore,rightScore,widened,problem\n");
        for (FileReview f : files) {
            String file = quote(f.merged().getFileName().toString());
            if (f.review() == null) {
                sb.append(file).append(",,,,,,,,,,").append(quote(f.problem())).append('\n');
                continue;
            }
            for (MemberReview m : f.review().members()) {
                for (HunkChoice h : m.hunks()) {
                    sb.append(file).append(',').append(quote(m.key())).append(',').append(h.leftLine()).append(',')
                            .append(h.rightLine()).append(',').append(h.mergedLine()).append(',').append(h.choice())
                            .append(',').append(h.exact() == null ? "" : h.exact()).append(',')
                            .append(String.format(Locale.ROOT, "%.4f,%.4f", h.leftScore(), h.rightScore()))
                            .append(',').append(h.widened()).append(",\n");
                }
            }
            for (String key : f.review().missingInMerged()) {
                sb.append(file).append(',').append(quote(key)).append(",,,,,,,,,").append(quote("マージした結果にない"))
                        .append('\n');
            }
        }
        return sb.toString();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static List<Path> javaFiles(Path root) {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".java")).sorted()
                    .collect(java.util.stream.Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** ファイル名 → パスの一覧。手動マージのフォルダーの中は除く。 */
    private static Map<String, List<Path>> index(Path root, Path mergedRoot) {
        Map<String, List<Path>> result = new HashMap<>();
        for (Path p : javaFiles(root.toAbsolutePath().normalize())) {
            if (!p.startsWith(mergedRoot)) {
                result.computeIfAbsent(p.getFileName().toString(), k -> new ArrayList<>()).add(p);
            }
        }
        return result;
    }

    private static Path pick(List<Path> candidates, String pkg, Charset charset, String side) {
        if (candidates == null) {
            throw new IllegalStateException(side + " に同じ名前のファイルがない");
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        List<Path> samePackage = candidates.stream().filter(p -> packageOf(read(p, charset)).equals(pkg)).collect(java.util.stream.Collectors.toList());
        if (samePackage.size() != 1) {
            throw new IllegalStateException(side + " に同じ名前のファイルが " + candidates.size()
                    + " 個あり、package で 1 つに決まらない");
        }
        return samePackage.get(0);
    }

    private static String packageOf(String text) {
        Matcher m = PACKAGE.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    private static JavaSource parse(Path file, Charset charset) {
        try {
            return JavaSource.parse(read(file, charset));
        } catch (RuntimeException e) {
            throw new IllegalStateException(file + ": " + e.getMessage(), e);
        }
    }

    private static String read(Path file, Charset charset) {
        try {
            return Compat.readString(file, charset);
        } catch (CharacterCodingException e) {
            throw new IllegalStateException(file + " を " + charset + " として読めない（--encoding で文字コードを指定する）");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 使い方: FolderReview &lt;left のフォルダー&gt; &lt;right のフォルダー&gt; &lt;手動マージのフォルダー&gt;
     * [--encoding=MS932] [--csv=出力先.csv] [--low=0.2] [--margin=0.1] [--comments]
     */
    public static void main(String[] args) throws IOException {
        List<String> paths = new ArrayList<>();
        Charset charset = StandardCharsets.UTF_8;
        Path csv = null;
        double low = 0.2;
        double margin = 0.1;
        boolean comments = false;
        for (String a : args) {
            if (a.startsWith("--encoding=")) {
                charset = Charset.forName(a.substring(11));
            } else if (a.startsWith("--csv=")) {
                csv = java.nio.file.Paths.get(a.substring(6));
            } else if (a.startsWith("--low=")) {
                low = Double.parseDouble(a.substring(6));
            } else if (a.startsWith("--margin=")) {
                margin = Double.parseDouble(a.substring(9));
            } else if (a.equals("--comments")) {
                comments = true;
            } else {
                paths.add(a);
            }
        }
        if (paths.size() != 3) {
            System.err.println("使い方: <left のフォルダー> <right のフォルダー> <手動マージのフォルダー>"
                    + " [--encoding=MS932] [--csv=出力先.csv] [--low=0.2] [--margin=0.1] [--comments]");
            System.exit(2);
        }
        FolderReview review = of(java.nio.file.Paths.get(paths.get(0)), java.nio.file.Paths.get(paths.get(1)), java.nio.file.Paths.get(paths.get(2)),
                Options.defaults().thresholds(low, margin).commentsAsTerms(comments), charset);
        Compat.utf8(System.out).print(review.report());
        if (csv != null) {
            Compat.writeString(csv, "﻿" + review.csv(), StandardCharsets.UTF_8); // Excel で開けるよう BOM つき
        }
    }
}
