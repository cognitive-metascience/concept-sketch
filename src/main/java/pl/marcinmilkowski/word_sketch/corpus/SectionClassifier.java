package pl.marcinmilkowski.word_sketch.corpus;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Assigns a coarse section class to a heading path: {@code abstract}, {@code intro},
 * {@code methods}, {@code results}, {@code discussion}, {@code conclusion}, {@code backmatter},
 * or {@code body} (prose under a topical heading, or under none). The innermost recognised title decides, so "Experiment 1 &gt; Method &gt;
 * Participants" is methods; when no title is recognised the JATS {@code sec-type} of the
 * top-level section is used.
 */
public final class SectionClassifier {

    public static final String ABSTRACT = "abstract";
    public static final String BODY = "body";
    public static final String BACKMATTER = "backmatter";

    /** Whole-heading match: back-matter headings are fixed phrases. */
    private static final Pattern BACK_MATTER = Pattern.compile(
            "^(conflicts? of interests?( statement)?|author contributions?|funding( information)?|"
            + "acknowledge?ments?|data availability( statement)?|ethics( statement)?|footnotes|notes|"
            + "supplementary (material|materials|information|data)|publisher s note|abbreviations|"
            + "disclosure statement|declaration of interests?)$");

    /** Checked in this order; the first matching rule wins for a title. */
    private static final List<Map.Entry<String, Pattern>> RULES = List.of(
            Map.entry(ABSTRACT, words("abstract")),
            Map.entry(BACKMATTER, BACK_MATTER),
            Map.entry("methods", words("methods?", "methodology", "materials", "participants", "procedures?",
                    "apparatus", "stimuli", "measures", "design", "data analys[ie]s", "statistical analys[ie]s", "analys[ie]s",
                    "data collection", "sample", "subjects")),
            Map.entry("results", words("results?", "findings")),
            Map.entry("discussion", words("discussion", "limitations", "strengths")),
            Map.entry("conclusion", words("conclusions?", "concluding remarks", "summary", "outlook",
                    "future directions")),
            Map.entry("intro", words("introduction", "background")));

    private static final Pattern REFERENCES = Pattern.compile("^(references|bibliography|literature cited|works cited)$");

    private SectionClassifier() {}

    /**
     * @param path       heading titles from the top level down to the current heading
     * @param topSecType JATS {@code sec-type} of the top-level section (may be empty)
     */
    public static String classify(List<String> path, String topSecType) {
        for (int i = path.size() - 1; i >= 0; i--) {
            String cls = classifyTitle(path.get(i));
            if (cls != null) return cls;
        }
        String fromType = classifyTitle(topSecType.replace('|', ' '));
        return fromType != null ? fromType : BODY;
    }

    /** True for stand-alone back-matter headings (acknowledgments, funding, notes ...). */
    public static boolean isBackMatterHeading(String text) {
        return BACK_MATTER.matcher(normalize(text)).find();
    }

    /** True for the heading that opens the reference list. */
    public static boolean isReferencesHeading(String text) {
        return REFERENCES.matcher(normalize(text)).find();
    }

    private static String classifyTitle(String title) {
        String norm = normalize(title);
        if (norm.isEmpty()) return null;
        for (Map.Entry<String, Pattern> rule : RULES) {
            if (rule.getValue().matcher(norm).find()) return rule.getKey();
        }
        return null;
    }

    /** Lower-case words separated by single spaces; punctuation and digits removed. */
    static String normalize(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ").strip();
    }

    /** Words that may precede the section keyword: "General Discussion", "Study 2: Method". */
    private static final String QUALIFIERS =
            "(?:(?:general|main|overall|preliminary|final|brief|pilot|study|studies|experiment|experiments)\\s+)*";

    /**
     * The heading must begin with one of the keywords, after optional qualifiers; a keyword
     * inside a topical heading ("Controversial Findings", "... unimodal stimuli ...") does not count.
     */
    private static Pattern words(String... alternatives) {
        return Pattern.compile("^" + QUALIFIERS + "(" + String.join("|", alternatives) + ")\\b");
    }
}
