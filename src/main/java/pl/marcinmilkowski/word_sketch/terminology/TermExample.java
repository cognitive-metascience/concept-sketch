package pl.marcinmilkowski.word_sketch.terminology;

/** A sentence in which a term occurs, with the name of its document. */
public record TermExample(String document, String text) {}
