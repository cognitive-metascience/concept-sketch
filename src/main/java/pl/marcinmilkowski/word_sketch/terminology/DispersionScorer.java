package pl.marcinmilkowski.word_sketch.terminology;

import java.util.Map;

/**
 * Dispersion of a term over groups (for example journal specialties): counts are divided by
 * each group's token total, the rates are normalised to a distribution, and its entropy is
 * divided by ln K, where K is the number of groups with tokens. 1 means the term is equally
 * frequent everywhere, 0 means it is confined to one group.
 */
public final class DispersionScorer {

    private DispersionScorer() {}

    /** Normalised entropy of the per-group rates; 0 when fewer than two groups have tokens or the term never occurs. */
    public static double normalizedEntropy(Map<String, Integer> counts, Map<String, Long> groupTokens) {
        double[] rates = groupTokens.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .mapToDouble(e -> counts.getOrDefault(e.getKey(), 0) / (double) e.getValue())
                .toArray();
        double total = 0;
        for (double r : rates) total += r;
        if (rates.length <= 1 || total == 0) return 0.0;
        double entropy = 0;
        for (double r : rates) {
            if (r > 0) entropy -= r / total * Math.log(r / total);
        }
        return entropy / Math.log(rates.length) + 0.0;
    }
}
