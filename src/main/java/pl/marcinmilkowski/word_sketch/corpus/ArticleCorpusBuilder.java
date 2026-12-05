package pl.marcinmilkowski.word_sketch.corpus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Splits a tagged CoNLL-U stream of Frontiers articles into one CoNLL-U file per article and
 * labels every kept sentence with its section and the article metadata, read from the JATS
 * originals. No re-tagging: token lines are copied as they are.
 *
 * <p>The stream is the tagged form of the plain-text corpus, one sentence per line of the
 * text, articles concatenated in file-name order, each opening with a "Journal Information"
 * line. Articles are matched to the JATS files in that order and checked by title. For each
 * article the converter</p>
 * <ul>
 *   <li>drops the header (journal fields, title, authors, affiliations and the bracketed
 *       {@code [corresp]}, {@code [edited]}, {@code [other]} lines), section headings,
 *       bracketed marker lines in the body, the reference list and the closing
 *       "Article Categories" block;</li>
 *   <li>writes before each kept sentence the comments {@code section}, {@code heading},
 *       {@code specialty}, {@code year} and {@code category}, which BlackLab stores as
 *       attributes of the sentence span; {@code # text} and {@code # sent_id} are not copied.</li>
 * </ul>
 */
public final class ArticleCorpusBuilder {

    private static final Logger logger = LoggerFactory.getLogger(ArticleCorpusBuilder.class);

    private static final String ARTICLE_START = "Journal Information";
    private static final String ARTICLE_END = "Article Categories";
    private static final Pattern MARKER = Pattern.compile("^\\[[A-Za-z][\\w-]*\\]");
    /** Placeholder left where a display formula was, e.g. "[ Formula ID : E1 ]". */
    private static final Pattern FORMULA = Pattern.compile("^\\[\\s*Formula ID\\b");
    private static final Pattern HEADER_FIELD = Pattern.compile(
            "^(Psychology\\.?|Psychol\\.|(Journal Abbreviation|ISSN|ISBN|Publisher|License|Product Information"
            + "|epreprint publication date):.*)$");
    /**
     * Header lines after the journal fields that may hold the title. Licence lines, book-review
     * product fields and funding blocks (grant numbers, funders) can come first; a line is taken
     * as the title only if it matches an expected JATS title, so a wide window is safe.
     */
    private static final int TITLE_CANDIDATES = 40;
    /** Header lines are searched for markers and "Abstract" only this far after the title. */
    private static final int HEADER_WINDOW = 60;
    /** How many JATS files ahead of the expected one are tried when a title does not match. */
    private static final int XML_LOOKAHEAD = 50;
    /** Headings are short; longer sentences are never taken for one. */
    private static final int MAX_HEADING_WORDS = 25;

    /** Counts and mismatches of one build. */
    public record Report(int articles, int matched, List<String> unmatchedTitles, List<String> unusedXml) {}

    private record Sentence(String text, List<String> tokens) {}

    private final List<Path> xmlFiles;
    private final Map<Integer, JatsArticle> parsed = new HashMap<>();

    /** @param xmlDir directory of {@code *.xml} JATS files, matched in file-name order */
    public ArticleCorpusBuilder(Path xmlDir) throws IOException {
        try (Stream<Path> files = Files.list(xmlDir)) {
            xmlFiles = files.filter(f -> f.getFileName().toString().endsWith(".xml")).sorted().toList();
        }
    }

    /** Converts {@code taggedConllu} into per-article files plus {@code articles.tsv} in {@code outDir}. */
    public Report build(Path taggedConllu, Path outDir) throws IOException {
        Files.createDirectories(outDir);
        Run run = new Run(outDir);
        try (BufferedReader in = Files.newBufferedReader(taggedConllu, StandardCharsets.UTF_8);
             BufferedWriter tsv = Files.newBufferedWriter(outDir.resolve("articles.tsv"), StandardCharsets.UTF_8)) {
            tsv.write("file\tdoi\tyear\tcategory\tspecialty\tsentences\ttitle\n");
            run.tsv = tsv;
            List<Sentence> article = null;
            String text = null;
            List<String> tokens = new ArrayList<>();
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (line.isBlank()) {
                    if (!tokens.isEmpty()) {
                        Sentence s = new Sentence(text != null ? text : surface(tokens), tokens);
                        if (s.text().equals(ARTICLE_START)) {
                            if (article != null) run.article(article);
                            article = new ArrayList<>();
                        }
                        if (article != null) article.add(s);
                    }
                    text = null;
                    tokens = new ArrayList<>();
                } else if (line.startsWith("# text = ")) {
                    text = line.substring(9).strip();
                } else if (!line.startsWith("#")) {
                    tokens.add(line);
                }
            }
            if (!tokens.isEmpty() && article != null) article.add(new Sentence(text != null ? text : surface(tokens), tokens));
            if (article != null) run.article(article);
        }
        for (int j = run.nextXml; j < xmlFiles.size(); j++) run.unusedXml.add(id(j));
        logger.info("Articles: {}, matched to JATS: {}, without JATS: {}, JATS without article: {}",
                run.count, run.matched, run.unmatchedTitles.size(), run.unusedXml.size());
        return new Report(run.count, run.matched, run.unmatchedTitles, run.unusedXml);
    }

    /** State of one conversion run. */
    private final class Run {
        final Path outDir;
        BufferedWriter tsv;
        int count;
        int matched;
        int nextXml;
        final List<String> unmatchedTitles = new ArrayList<>();
        final List<String> unusedXml = new ArrayList<>();

        Run(Path outDir) {
            this.outDir = outDir;
        }

        void article(List<Sentence> sents) throws IOException {
            count++;
            int titleIdx = 1;
            while (titleIdx < sents.size() && HEADER_FIELD.matcher(sents.get(titleIdx).text()).matches()) titleIdx++;
            // The title is one header line, or two when the tagger split it ("STOP TALKING!" + rest).
            JatsArticle jats = null;
            int end = Math.min(sents.size(), titleIdx + TITLE_CANDIDATES);
            for (int k = titleIdx; jats == null && k < end; k++) {
                jats = match(sents.get(k).text());
                if (jats == null && k + 1 < sents.size()) {
                    jats = match(sents.get(k).text() + " " + sents.get(k + 1).text());
                }
                if (jats != null) titleIdx = k;
            }
            String title = titleIdx < sents.size() ? sents.get(titleIdx).text() : "";
            String file;
            if (jats != null) {
                matched++;
                file = jats.id();
            } else {
                unmatchedTitles.add(title);
                file = String.format("unmatched-%06d", count);
                jats = new JatsArticle(file, "", title, "", "", headerSpecialty(sents, titleIdx), "", List.of());
            }

            int written = write(sents, bodyStart(sents, titleIdx), jats, outDir.resolve(file + ".conllu"));
            tsv.write(String.join("\t", file, jats.doi(), jats.year(), jats.category(), jats.specialty(),
                    Integer.toString(written), title.replace('\t', ' ')) + "\n");
        }

        /** The JATS article at or shortly after the expected position whose title matches. */
        private JatsArticle match(String title) throws IOException {
            int last = Math.min(xmlFiles.size(), nextXml + XML_LOOKAHEAD);
            for (int j = nextXml; j < last; j++) {
                JatsArticle candidate = jats(j);
                if (sameTitle(title, candidate.title())) {
                    for (int skipped = nextXml; skipped < j; skipped++) unusedXml.add(id(skipped));
                    for (int k = nextXml; k <= j; k++) parsed.remove(k);
                    nextXml = j + 1;
                    return candidate;
                }
            }
            return null;
        }
    }

    /** First sentence of the body: after the last header marker line, else at "Abstract", else after the title. */
    private static int bodyStart(List<Sentence> sents, int titleIdx) {
        int window = Math.min(sents.size(), titleIdx + 1 + HEADER_WINDOW);
        int abstractIdx = -1;
        for (int i = titleIdx + 1; i < window; i++) {
            if (sents.get(i).text().equals("Abstract")) {
                abstractIdx = i;
                break;
            }
        }
        int limit = abstractIdx >= 0 ? abstractIdx : window;
        int lastMarker = -1;
        for (int i = titleIdx + 1; i < limit; i++) {
            if (MARKER.matcher(sents.get(i).text()).find()) lastMarker = i;
        }
        if (lastMarker >= 0) return lastMarker + 1;
        return abstractIdx >= 0 ? abstractIdx : titleIdx + 1;
    }

    private static String headerSpecialty(List<Sentence> sents, int titleIdx) {
        int window = Math.min(sents.size(), titleIdx + 1 + HEADER_WINDOW);
        for (int i = titleIdx + 1; i < window; i++) {
            String s = JatsArticleReader.specialtyIn(sents.get(i).text());
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    /** Writes the kept body sentences of one article; returns how many were written. */
    private static int write(List<Sentence> sents, int start, JatsArticle jats, Path file) throws IOException {
        List<JatsArticle.Heading> headings = jats.headings();
        String abstractKey = textKey(jats.abstractText());
        int nextHeading = 0;
        String section = SectionClassifier.BODY;
        String heading = "";
        int written = 0;
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            for (int i = start; i < sents.size(); i++) {
                Sentence s = sents.get(i);
                String text = s.text();
                if (text.startsWith(ARTICLE_END) || SectionClassifier.isReferencesHeading(text)) break;
                if (MARKER.matcher(text).find() || FORMULA.matcher(text).find()) continue;
                // Older articles carry the specialty note in the body, without a marker.
                if (!JatsArticleReader.specialtyIn(text).isEmpty()) continue;
                if (s.tokens().size() <= MAX_HEADING_WORDS) {
                    String norm = SectionClassifier.normalize(text);
                    if (norm.equals("abstract")) {
                        section = SectionClassifier.ABSTRACT;
                        heading = "Abstract";
                        continue;
                    }
                    int k = findHeading(headings, nextHeading, norm);
                    if (k >= 0) {
                        JatsArticle.Heading h = headings.get(k);
                        section = SectionClassifier.classify(h.path(), h.topSecType());
                        heading = h.title();
                        nextHeading = k + 1;
                        continue;
                    }
                    if (SectionClassifier.isBackMatterHeading(text)) {
                        section = SectionClassifier.BACKMATTER;
                        heading = text.replaceAll("[.:\\s]+$", "");
                        continue;
                    }
                }
                if (section.equals(SectionClassifier.ABSTRACT) && !abstractKey.isEmpty()
                        && !abstractKey.contains(textKey(text))) {
                    // The abstract has no closing heading when the body opens without one.
                    section = SectionClassifier.BODY;
                    heading = "";
                }
                comment(out, "section", section);
                comment(out, "heading", heading);
                comment(out, "specialty", jats.specialty());
                comment(out, "year", jats.year());
                comment(out, "category", jats.category());
                for (String token : s.tokens()) out.write(token + "\n");
                out.write("\n");
                written++;
            }
        }
        return written;
    }

    private static int findHeading(List<JatsArticle.Heading> headings, int from, String norm) {
        if (norm.isEmpty()) return -1;
        for (int k = from; k < headings.size(); k++) {
            if (SectionClassifier.normalize(headings.get(k).title()).equals(norm)) return k;
        }
        return -1;
    }

    private static void comment(BufferedWriter out, String key, String value) throws IOException {
        if (!value.isEmpty()) out.write("# " + key + " = " + value.replaceAll("\\s+", " ") + "\n");
    }

    /** Titles match when their letters and digits agree over the first 60 characters, or one is a prefix of the other. */
    static boolean sameTitle(String a, String b) {
        String x = titleKey(a);
        String y = titleKey(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        if (x.equals(y)) return true;
        String shorter = x.length() <= y.length() ? x : y;
        String longer = shorter == x ? y : x;
        return shorter.length() >= 15 && longer.startsWith(shorter);
    }

    private static String titleKey(String title) {
        String key = textKey(title);
        return key.length() > 60 ? key.substring(0, 60) : key;
    }

    /** Lower-case letters and digits only, so tokenisation and markup differences do not matter. */
    private static String textKey(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String surface(List<String> tokens) {
        StringBuilder sb = new StringBuilder();
        for (String t : tokens) {
            String[] cols = t.split("\t", 3);
            if (cols.length > 1 && !cols[0].contains("-") && !cols[0].contains(".")) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(cols[1]);
            }
        }
        return sb.toString();
    }

    private JatsArticle jats(int index) throws IOException {
        JatsArticle a = parsed.get(index);
        if (a == null) {
            a = JatsArticleReader.read(xmlFiles.get(index));
            parsed.put(index, a);
        }
        return a;
    }

    private String id(int index) {
        return xmlFiles.get(index).getFileName().toString().replaceFirst("\\.xml$", "");
    }
}
