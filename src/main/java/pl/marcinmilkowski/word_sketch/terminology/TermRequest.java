package pl.marcinmilkowski.word_sketch.terminology;

import pl.marcinmilkowski.word_sketch.corpus.SectionClassifier;

import java.util.Set;

/**
 * Parameters of one extraction.
 *
 * @param frames     frame names to use; empty means all
 * @param sections   sentence sections to search; empty means no section filter
 * @param minDocs    minimum number of documents a candidate must occur in
 * @param top        maximum number of candidates returned
 * @param stratum    1, 2 or 3 (three words or more) to return one stratum, null for the fused list
 * @param groupField article metadata column used for the group counts and dispersion
 * @param stopHeads  head lemmas that are never terms
 */
public record TermRequest(Set<String> frames, Set<String> sections, int minDocs, int top, Integer stratum,
                          String groupField, Set<String> stopHeads) {

    /** All frames, every section except back matter, at least 3 documents, top 200, fused strata, grouped by specialty. */
    public static TermRequest defaults() {
        return new TermRequest(Set.of(),
                Set.of(SectionClassifier.ABSTRACT, SectionClassifier.BODY, "intro", "methods", "results",
                        "discussion", "conclusion"),
                3, 200, null, "specialty", TermFrameConfig.loadDefault().stopHeads());
    }

    public TermRequest withFrames(Set<String> value) {
        return new TermRequest(value, sections, minDocs, top, stratum, groupField, stopHeads);
    }

    public TermRequest withSections(Set<String> value) {
        return new TermRequest(frames, value, minDocs, top, stratum, groupField, stopHeads);
    }

    public TermRequest withMinDocs(int value) {
        return new TermRequest(frames, sections, value, top, stratum, groupField, stopHeads);
    }

    public TermRequest withTop(int value) {
        return new TermRequest(frames, sections, minDocs, value, stratum, groupField, stopHeads);
    }

    public TermRequest withStratum(Integer value) {
        return new TermRequest(frames, sections, minDocs, top, value, groupField, stopHeads);
    }

    public TermRequest withGroupField(String value) {
        return new TermRequest(frames, sections, minDocs, top, stratum, value, stopHeads);
    }

    public TermRequest withStopHeads(Set<String> value) {
        return new TermRequest(frames, sections, minDocs, top, stratum, groupField, value);
    }
}
