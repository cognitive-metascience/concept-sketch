package pl.marcinmilkowski.word_sketch.terminology;

/**
 * A BCQL pattern that finds head nouns of terms; label {@code 2:} marks the head noun.
 *
 * @param rowHint what the frame suggests about the term: link, kind, named or contrast
 */
public record TermFrame(String name, String bcql, String rowHint, String description) {}
