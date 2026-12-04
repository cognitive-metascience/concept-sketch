package pl.marcinmilkowski.word_sketch.terminology;

import java.util.List;

/** Ranked candidates of one extraction, with the number of frame hits and the time taken. */
public record TermResult(List<TermCandidate> candidates, int hits, long millis) {}
