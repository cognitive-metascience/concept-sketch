package pl.marcinmilkowski.word_sketch.query;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A dependency relation pattern simple enough to be answered from the forward index in one
 * pass over the headword's occurrences (see {@link DependencyProfile}): one arc between the
 * headword ({@code 1:}) and the collocate ({@code 2:}), each end filtered by XPOS only, and
 * optionally a required child of the arc's source, as in
 * <pre>
 *   1:[lemma="model" &amp; xpos="NN.*"] -amod-&gt; 2:[xpos="JJ.*"]
 *   2:[xpos="JJ.*"] -nsubj-&gt; 1:[lemma="model" &amp; xpos="NN.*"] ; -cop-&gt; []
 * </pre>
 * Every other pattern is left to BlackLab ({@link #parse} returns empty).
 *
 * @param headwordToken     the BCQL token that finds the headword's occurrences, {@code [lemma="..."]}
 * @param headwordIsSource  whether the headword is the arc's source (head) rather than its target
 * @param deprel            the arc's relation, matched literally
 * @param sourceXpos        XPOS filter on the source, or {@code null} for any
 * @param targetXpos        XPOS filter on the target, or {@code null} for any
 * @param sourceChildDeprel a relation the source must also have to some child, or {@code null}
 */
record DependencyArc(
        String headwordToken,
        boolean headwordIsSource,
        Pattern deprel,
        @Nullable Pattern sourceXpos,
        @Nullable Pattern targetXpos,
        @Nullable Pattern sourceChildDeprel) {

    private static final String QUOTED = "\"(?:[^\"\\\\]|\\\\.)*\"";
    private static final String CONSTRAINTS = "(?:[a-z]+\\s*=\\s*" + QUOTED + "(?:\\s*&\\s*[a-z]+\\s*=\\s*" + QUOTED + ")*)?";
    private static final String TOKEN = "([12]):\\[\\s*(" + CONSTRAINTS + ")\\s*\\]";
    private static final String DEPREL = "([a-z]+(?::[a-z]+)?)";
    private static final Pattern FULL = Pattern.compile(
            "\\s*" + TOKEN + "\\s+-" + DEPREL + "->\\s+" + TOKEN
                    + "(?:\\s*;\\s*-" + DEPREL + "->\\s*\\[\\s*\\])?\\s*");
    private static final Pattern CONSTRAINT = Pattern.compile("([a-z]+)\\s*=\\s*(" + QUOTED + ")");

    /** Recognises a single-arc pattern; empty for anything BlackLab has to answer itself. */
    static Optional<DependencyArc> parse(String pattern) {
        Matcher m = FULL.matcher(pattern);
        if (!m.matches()) return Optional.empty();
        String sourceLabel = m.group(1);
        String targetLabel = m.group(4);
        if (sourceLabel.equals(targetLabel)) return Optional.empty();
        Map<String, String> source = constraints(m.group(2));
        Map<String, String> target = constraints(m.group(5));
        if (source == null || target == null) return Optional.empty();
        boolean headwordIsSource = sourceLabel.equals("1");
        Map<String, String> headword = headwordIsSource ? source : target;
        Map<String, String> collocate = headwordIsSource ? target : source;
        if (!headword.containsKey("lemma") || collocate.containsKey("lemma")) return Optional.empty();
        String child = m.group(6);
        return Optional.of(new DependencyArc(
                "[lemma=" + headword.get("lemma") + "]",
                headwordIsSource,
                Pattern.compile(Pattern.quote(m.group(3))),
                xpos(source),
                xpos(target),
                child == null ? null : Pattern.compile(Pattern.quote(child))));
    }

    /** True when {@code xpos} passes the filter; XPOS is an insensitive annotation, so case is ignored. */
    static boolean matches(@Nullable Pattern filter, String xpos) {
        return filter == null || filter.matcher(xpos).matches();
    }

    /** Attribute name to its quoted value; {@code null} if an attribute other than lemma or xpos occurs. */
    private static @Nullable Map<String, String> constraints(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher c = CONSTRAINT.matcher(text);
        while (c.find()) {
            String name = c.group(1);
            if (!name.equals("lemma") && !name.equals("xpos")) return null;
            if (out.put(name, c.group(2)) != null) return null;
        }
        return out;
    }

    private static @Nullable Pattern xpos(Map<String, String> constraints) {
        String quoted = constraints.get("xpos");
        if (quoted == null) return null;
        String regex = quoted.substring(1, quoted.length() - 1).replace("\\\"", "\"");
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
