package pl.marcinmilkowski.word_sketch.terminology;

/**
 * One match of a term in a frame.
 *
 * @param group value of the grouping field of the document; null or empty when unknown
 */
public record TermOccurrence(String term, String frame, int docId, String group) {}
