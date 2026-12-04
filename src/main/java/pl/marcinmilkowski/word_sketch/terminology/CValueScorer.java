package pl.marcinmilkowski.word_sketch.terminology;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nested C-value (Frantzi et al.). Every occurrence also counts for each of its word-suffixes
 * (the terms that end at the same head). C(a) = (1 + ln |a|) * max(f(a) - mean f(b), 0), where b
 * ranges over the longer candidates that end in a. Candidates are then filtered by document
 * frequency, grouped into strata by length, and the strata can be fused by reciprocal rank.
 */
public final class CValueScorer {

    private static final int RRF_K = 60;
    private static final int MAX_STRATUM = 3;
    private static final Comparator<TermCandidate> BY_SCORE =
            Comparator.comparingDouble(TermCandidate::cValue).reversed()
                    .thenComparing(Comparator.comparingInt(TermCandidate::frequency).reversed())
                    .thenComparing(TermCandidate::term);

    private final int minDocs;

    /** @param minDocs candidates found in fewer documents are dropped (after the C-value is computed) */
    public CValueScorer(int minDocs) {
        this.minDocs = minDocs;
    }

    private static final class Tally {
        int frequency;
        final Set<Integer> docs = new HashSet<>();
        final Map<String, Integer> frames = new HashMap<>();
        final Map<String, Integer> groups = new HashMap<>();
        double supertermFrequency;
        int supertermCount;
    }

    /** Scores all candidates (terms and their suffixes) with at least {@code minDocs} documents. */
    public List<TermCandidate> score(Collection<TermOccurrence> occurrences) {
        Map<String, Tally> tallies = new LinkedHashMap<>();
        for (TermOccurrence o : occurrences) {
            for (String suffix : suffixes(o.term())) {
                Tally t = tallies.computeIfAbsent(suffix, k -> new Tally());
                t.frequency++;
                t.docs.add(o.docId());
                t.frames.merge(o.frame(), 1, Integer::sum);
                if (o.group() != null && !o.group().isEmpty()) t.groups.merge(o.group(), 1, Integer::sum);
            }
        }
        tallies.forEach((term, t) -> {
            List<String> suffixes = suffixes(term);
            for (String suffix : suffixes.subList(1, suffixes.size())) {
                Tally shorter = tallies.get(suffix);
                shorter.supertermFrequency += t.frequency;
                shorter.supertermCount++;
            }
        });
        List<TermCandidate> out = new ArrayList<>();
        tallies.forEach((term, t) -> {
            if (t.docs.size() < minDocs) return;
            int length = term.split(" ").length;
            double penalty = t.supertermCount == 0 ? 0 : t.supertermFrequency / t.supertermCount;
            double cValue = (1 + Math.log(length)) * Math.max(t.frequency - penalty, 0);
            out.add(new TermCandidate(term, length, t.frequency, t.docs.size(), cValue, 0.0,
                    Map.copyOf(t.frames), Map.copyOf(t.groups), List.of()));
        });
        out.sort(BY_SCORE);
        return out;
    }

    /** The term followed by its proper word-suffixes, longest first. */
    private static List<String> suffixes(String term) {
        List<String> out = new ArrayList<>();
        out.add(term);
        for (int space = term.indexOf(' '); space >= 0; space = term.indexOf(' ', space + 1)) {
            out.add(term.substring(space + 1));
        }
        return out;
    }

    /** Stratum of a term: its length in words, capped at 3. */
    public static int stratum(int length) {
        return Math.min(length, MAX_STRATUM);
    }

    /** Candidates by stratum 1, 2 and 3 (3 means three words or more), each ranked by C-value; all keys are present. */
    public static Map<Integer, List<TermCandidate>> byStratum(List<TermCandidate> candidates) {
        Map<Integer, List<TermCandidate>> strata = new LinkedHashMap<>();
        for (int s = 1; s <= MAX_STRATUM; s++) strata.put(s, new ArrayList<>());
        candidates.forEach(c -> strata.get(stratum(c.length())).add(c));
        strata.values().forEach(list -> list.sort(BY_SCORE));
        return strata;
    }

    /** Reciprocal-rank fusion of the strata: score 1/(60 + rank), ties broken by C-value, then term. */
    public static List<TermCandidate> fuse(Map<Integer, List<TermCandidate>> strata) {
        Map<TermCandidate, Double> fused = new HashMap<>();
        strata.values().forEach(list -> {
            for (int i = 0; i < list.size(); i++) fused.merge(list.get(i), 1.0 / (RRF_K + i + 1), Double::sum);
        });
        return fused.entrySet().stream()
                .sorted(Comparator.<Map.Entry<TermCandidate, Double>>comparingDouble(Map.Entry::getValue).reversed()
                        .thenComparing(e -> e.getKey().cValue(), Comparator.reverseOrder())
                        .thenComparing(e -> e.getKey().term()))
                .map(Map.Entry::getKey)
                .toList();
    }
}
