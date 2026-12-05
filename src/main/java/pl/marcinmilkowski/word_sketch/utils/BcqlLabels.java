package pl.marcinmilkowski.word_sketch.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Capture labels shared by the grammar and the BlackLab engine.
 *
 * <p>Grammar patterns follow the Sketch Engine convention of numbered positions:
 * {@code 1:} marks the headword and {@code 2:} the collocate. BlackLab 5 BCQL requires
 * capture names to start with a letter, so patterns are translated to {@link #HEAD} and
 * {@link #COLLOCATE} once, where they are handed to the query parser. Text inside quoted
 * strings is never changed.</p>
 */
public final class BcqlLabels {

    /** BlackLab capture name of the headword position ({@code 1:} in grammar patterns). */
    public static final String HEAD = "head";

    /** BlackLab capture name of the collocate position ({@code 2:} in grammar patterns). */
    public static final String COLLOCATE = "coll";

    private static final Pattern QUOTED = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"");

    /** A numbered label 1 or 2 before a token, wildcard or group; at the end of an unquoted
     *  segment it precedes a quoted token. */
    private static final Pattern NUMBERED_LABEL = Pattern.compile("(?<![\\w,{])([12]):(?=[\\[\"_(]|\\z)");

    private BcqlLabels() {}

    /**
     * True iff a numbered label {@code 2:} (the collocate) occurs outside quoted strings, using
     * the same rules as {@link #toBlackLab}: {@code 2:[}, {@code 2:"x"}, {@code 2:_}, {@code 2:(};
     * not {@code 12:[}.
     */
    public static boolean hasCollocate(String bcql) {
        if (bcql == null) return false;
        Matcher quoted = QUOTED.matcher(bcql);
        int from = 0;
        while (quoted.find()) {
            if (hasCollocateLabel(bcql.substring(from, quoted.start()))) return true;
            from = quoted.end();
        }
        return hasCollocateLabel(bcql.substring(from));
    }

    private static boolean hasCollocateLabel(String unquoted) {
        Matcher m = NUMBERED_LABEL.matcher(unquoted);
        while (m.find()) {
            if (m.group(1).equals("2")) return true;
        }
        return false;
    }

    /** Rewrites {@code 1:} and {@code 2:} labels outside quoted strings to BlackLab capture names. */
    public static String toBlackLab(String bcql) {
        StringBuilder out = new StringBuilder(bcql.length() + 8);
        Matcher quoted = QUOTED.matcher(bcql);
        int from = 0;
        while (quoted.find()) {
            out.append(renameLabels(bcql.substring(from, quoted.start()))).append(quoted.group());
            from = quoted.end();
        }
        return out.append(renameLabels(bcql.substring(from))).toString();
    }

    private static String renameLabels(String unquoted) {
        Matcher m = NUMBERED_LABEL.matcher(unquoted);
        StringBuilder out = new StringBuilder(unquoted.length() + 8);
        while (m.find()) {
            m.appendReplacement(out, (m.group(1).equals("1") ? HEAD : COLLOCATE) + ":");
        }
        m.appendTail(out);
        return out.toString();
    }
}
