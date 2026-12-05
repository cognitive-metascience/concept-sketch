package pl.marcinmilkowski.word_sketch.corpus;

import java.util.List;

/**
 * Metadata and section outline of one JATS article.
 *
 * @param id        file name without extension, e.g. {@code fpsyg-09-00001}
 * @param doi       article DOI, or empty
 * @param title     article title as plain text
 * @param year      publication year (electronic, else collection), or empty
 * @param category  article category, e.g. {@code Original Research}, or empty
 * @param specialty    specialty section of the journal, e.g. {@code Cognition}, or empty
 * @param abstractText text of the abstract(s), or empty
 * @param headings     body section headings in document order
 */
public record JatsArticle(String id, String doi, String title, String year, String category,
                          String specialty, String abstractText, List<Heading> headings) {

    /**
     * A body section heading.
     *
     * @param title      heading text
     * @param path       titles from the top-level section down to this one (inclusive)
     * @param topSecType JATS {@code sec-type} of the top-level section, or empty
     */
    public record Heading(String title, List<String> path, String topSecType) {}
}
