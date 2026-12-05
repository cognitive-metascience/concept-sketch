package pl.marcinmilkowski.word_sketch.terminology;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Nested C-value as in the Python pilot: every occurrence also counts for each of its
 * suffixes that end at the head; C(a) = (1 + ln|a|) * max(f(a) - mean f(b), 0) over the
 * longer candidates b ending in a.
 */
@DisplayName("CValueScorer")
class CValueScorerTest {

    private static List<TermOccurrence> occurrences() {
        List<TermOccurrence> occ = new ArrayList<>();
        occ.add(new TermOccurrence("model", "this", 1, "A"));
        occ.add(new TermOccurrence("model", "as", 2, "B"));
        occ.add(new TermOccurrence("drift diffusion model", "this", 3, "A"));
        occ.add(new TermOccurrence("accumulator model", "as", 4, "A"));
        occ.add(new TermOccurrence("accumulator model", "as", 5, "B"));
        occ.add(new TermOccurrence("accumulator model", "this", 6, "B"));
        return occ;
    }

    private static Map<String, TermCandidate> byTerm(List<TermCandidate> cs) {
        return cs.stream().collect(Collectors.toMap(TermCandidate::term, Function.identity()));
    }

    @Test
    @DisplayName("frequencies include nested occurrences; documents are distinct doc ids")
    void nestedFrequencies() {
        Map<String, TermCandidate> c = byTerm(new CValueScorer(1).score(occurrences()));
        assertEquals(6, c.get("model").frequency());
        assertEquals(6, c.get("model").documents());
        assertEquals(1, c.get("diffusion model").frequency());
        assertEquals(3, c.get("accumulator model").frequency());
        assertEquals(3, c.get("drift diffusion model").length());
    }

    @Test
    @DisplayName("C-value: hand-computed values")
    void cValues() {
        Map<String, TermCandidate> c = byTerm(new CValueScorer(1).score(occurrences()));
        assertEquals(6 - 5.0 / 3, c.get("model").cValue(), 1e-9);
        assertEquals((1 + Math.log(2)) * 3, c.get("accumulator model").cValue(), 1e-9);
        assertEquals(0.0, c.get("diffusion model").cValue(), 1e-9);
        assertEquals(1 + Math.log(3), c.get("drift diffusion model").cValue(), 1e-9);
    }

    @Test
    @DisplayName("frame and group counts are kept per candidate, nested ones included")
    void frameAndGroupCounts() {
        TermCandidate model = byTerm(new CValueScorer(1).score(occurrences())).get("model");
        assertEquals(Map.of("this", 3, "as", 3), model.frameCounts());
        assertEquals(Map.of("A", 3, "B", 3), model.groupCounts());
    }

    @Test
    @DisplayName("minimum document frequency drops rare candidates")
    void minDocs() {
        Map<String, TermCandidate> c = byTerm(new CValueScorer(3).score(occurrences()));
        assertEquals(java.util.Set.of("model", "accumulator model"), c.keySet());
    }

    @Test
    @DisplayName("strata 1, 2 and 3+, each sorted by C-value descending")
    void strata() {
        Map<Integer, List<TermCandidate>> s = CValueScorer.byStratum(new CValueScorer(1).score(occurrences()));
        assertEquals(List.of("model"), s.get(1).stream().map(TermCandidate::term).toList());
        assertEquals(List.of("accumulator model", "diffusion model"), s.get(2).stream().map(TermCandidate::term).toList());
        assertEquals(List.of("drift diffusion model"), s.get(3).stream().map(TermCandidate::term).toList());
        assertEquals(3, CValueScorer.stratum(5));
    }

    @Test
    @DisplayName("reciprocal-rank fusion interleaves the strata: rank 1 of each stratum comes first")
    void fusion() {
        Map<Integer, List<TermCandidate>> s = CValueScorer.byStratum(new CValueScorer(1).score(occurrences()));
        List<String> fused = CValueScorer.fuse(s).stream().map(TermCandidate::term).toList();
        assertEquals(4, fused.size());
        assertEquals(java.util.Set.of("model", "accumulator model", "drift diffusion model"),
                java.util.Set.copyOf(fused.subList(0, 3)));
        assertEquals("diffusion model", fused.get(3));
    }
}
