package pl.marcinmilkowski.word_sketch.terminology;

import java.util.List;
import java.util.Map;

/**
 * A ranked term candidate. Frequency counts the term and every longer term that ends in it;
 * {@code documents} is the number of distinct documents among those occurrences.
 */
public record TermCandidate(String term, int length, int frequency, int documents, double cValue,
                            double dispersion, Map<String, Integer> frameCounts,
                            Map<String, Integer> groupCounts, List<TermExample> examples) {

    public TermCandidate withDispersion(double value) {
        return new TermCandidate(term, length, frequency, documents, cValue, value, frameCounts, groupCounts, examples);
    }

    public TermCandidate withExamples(List<TermExample> value) {
        return new TermCandidate(term, length, frequency, documents, cValue, dispersion, frameCounts, groupCounts, value);
    }
}
