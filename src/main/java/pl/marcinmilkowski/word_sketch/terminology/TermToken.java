package pl.marcinmilkowski.word_sketch.terminology;

/** One token of a parsed sentence, as read from the forward index. */
public record TermToken(int wordnum, String word, String lemma, String upos, String deprel, int head) {}
