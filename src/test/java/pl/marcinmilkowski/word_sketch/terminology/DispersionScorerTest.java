package pl.marcinmilkowski.word_sketch.terminology;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rate-normalised entropy: counts are divided by each group's token total, the rates are
 * normalised to a distribution, and its entropy is divided by ln K, K = groups with tokens.
 */
@DisplayName("DispersionScorer")
class DispersionScorerTest {

    @Test
    @DisplayName("nearly equal rates give nearly 1")
    void equalRates() {
        assertEquals(0.9997226475394071,
                DispersionScorer.normalizedEntropy(Map.of("A", 2, "B", 1), Map.of("A", 25L, "B", 13L)), 1e-9);
    }

    @Test
    @DisplayName("groups without the term still count in K")
    void absentGroupCounts() {
        assertEquals(0.630754763651843,
                DispersionScorer.normalizedEntropy(Map.of("A", 2, "B", 1), Map.of("A", 25L, "B", 13L, "C", 100L)), 1e-9);
    }

    @Test
    @DisplayName("one group only, or a single group overall, gives 0")
    void degenerate() {
        assertEquals(0.0, DispersionScorer.normalizedEntropy(Map.of("A", 5), Map.of("A", 25L, "B", 13L)), 1e-12);
        assertEquals(0.0, DispersionScorer.normalizedEntropy(Map.of("A", 5), Map.of("A", 25L)), 1e-12);
        assertEquals(0.0, DispersionScorer.normalizedEntropy(Map.of(), Map.of("A", 25L, "B", 13L)), 1e-12);
    }
}
