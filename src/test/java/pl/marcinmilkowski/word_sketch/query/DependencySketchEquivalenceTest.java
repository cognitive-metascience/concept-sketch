package pl.marcinmilkowski.word_sketch.query;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import pl.marcinmilkowski.word_sketch.config.GrammarConfig;
import pl.marcinmilkowski.word_sketch.config.GrammarConfigLoader;
import pl.marcinmilkowski.word_sketch.config.RelationConfig;
import pl.marcinmilkowski.word_sketch.config.RelationUtils;
import pl.marcinmilkowski.word_sketch.model.RelationType;
import pl.marcinmilkowski.word_sketch.model.sketch.WordSketchResult;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The single-pass dependency sketch must give exactly what the per-relation BlackLab queries
 * give: same collocates, counts, POS and logDice, for every dependency relation of the
 * production grammar and the most frequent content lemmas of two real articles.
 */
@DisplayName("Single-pass dependency sketch = per-relation BlackLab queries")
class DependencySketchEquivalenceTest {

    private static final int ALL = 100_000;

    /** A result reduced to the fields that must agree, in an order that ignores ties. */
    record Row(String lemma, String pos, long frequency, double logDice) {}

    static List<Row> rows(List<WordSketchResult> results) {
        return results.stream()
                .map(r -> new Row(r.lemma(), r.pos(), r.frequency(), r.logDice()))
                .sorted(Comparator.comparingDouble(Row::logDice).reversed().thenComparing(Row::lemma))
                .toList();
    }

    static List<RelationConfig> dependencyRelations() throws IOException {
        GrammarConfig grammar = GrammarConfigLoader.load(
                Paths.get(System.getProperty("user.dir"), "grammars", "relations.json"));
        return grammar.relations().stream()
                .filter(r -> r.relationType().orElse(null) == RelationType.DEP)
                .toList();
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @DisplayName("on two real articles")
    class RealArticles {

        private BlackLabQueryExecutor executor;
        private List<RelationConfig> relations;
        private List<String> lemmas;

        @BeforeAll
        void build(@TempDir Path tmp) throws IOException {
            Path corpus = MiniIndexFixture.fixtureDir("dep-corpus");
            MiniIndexFixture.build(tmp.resolve("index"), corpus);
            executor = new BlackLabQueryExecutor(tmp.resolve("index").toString());
            relations = dependencyRelations();
            lemmas = topContentLemmas(corpus, 30);
        }

        @AfterAll
        void close() throws IOException {
            if (executor != null) executor.close();
        }

        @Test
        @DisplayName("every dependency relation of the grammar runs in one pass")
        void everyRelationIsSupported() {
            assertTrue(executor.profilesSupported(), "the fixture index must take the single-pass route");
            assertFalse(relations.isEmpty());
            for (RelationConfig rel : relations) {
                String pattern = RelationUtils.buildFullPattern(rel, "model");
                assertTrue(DependencyArc.parse(pattern).isPresent(), rel.id() + ": " + pattern);
            }
        }

        @Test
        @DisplayName("identical collocates for every relation and the 30 most frequent content lemmas")
        void identicalResults() throws IOException {
            List<String> failures = new ArrayList<>();
            int nonEmpty = 0;
            Set<String> nonEmptyRelations = new java.util.TreeSet<>();
            for (String lemma : lemmas) {
                for (RelationConfig rel : relations) {
                    String pattern = RelationUtils.buildFullPattern(rel, lemma);
                    List<Row> expected = rows(executor.executeSurfaceCollocationsByQuery(pattern, 0.0, ALL));
                    List<Row> actual = rows(executor.executeSurfaceCollocations(pattern, 0.0, ALL));
                    if (!expected.equals(actual)) {
                        failures.add(lemma + " / " + rel.id() + "\n  expected " + expected + "\n  actual   " + actual);
                    }
                    if (!expected.isEmpty()) {
                        nonEmpty++;
                        nonEmptyRelations.add(rel.id());
                    }
                }
            }
            assertTrue(failures.isEmpty(), failures.size() + " differences:\n" + String.join("\n", failures));
            assertTrue(nonEmpty > 150, "too few non-empty comparisons to mean anything: " + nonEmpty);
            assertTrue(nonEmptyRelations.contains("dep_pred_adj"), "no predicative adjective compared");
            assertTrue(nonEmptyRelations.size() >= 20, "relations compared: " + nonEmptyRelations);
        }

        @Test
        @DisplayName("the full-sketch limit keeps the strongest collocates")
        void limitedResults() throws IOException {
            RelationConfig amod = relations.stream().filter(r -> r.id().equals("dep_amod")).findFirst().orElseThrow();
            String pattern = RelationUtils.buildFullPattern(amod, lemmas.get(0));
            List<Row> all = rows(executor.executeSurfaceCollocationsByQuery(pattern, 0.0, ALL));
            List<Row> top = rows(executor.executeSurfaceCollocations(pattern, 0.0, 3));
            assertEquals(Math.min(3, all.size()), top.size());
            assertEquals(all.get(0).logDice(), top.get(0).logDice());
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @DisplayName("on constructed sentences")
    class ConstructedSentences {

        private BlackLabQueryExecutor executor;

        /**
         * Sentence 1 has 400 tokens: "theory" (1) has its adjective "good" at token 400, and
         * token 3 "bad" modifies token 2. Sentence 2 is "nice theory .", where "theory" is token 2,
         * so a scan that leaked into sentence 1 would wrongly count "bad" for it. Sentences 3 and 4
         * give "theory" the adjectives "naïve" and "naive", which BlackLab groups as one lemma.
         * Sentence 5, "theory is is sound", has an adjective with two copulas.
         */
        @BeforeAll
        void build(@TempDir Path tmp) throws IOException {
            StringBuilder s = new StringBuilder("# text = long\n");
            s.append(line(1, "theory", "NOUN", "NN", 0, "root"));
            s.append(line(2, "word", "NOUN", "NN", 1, "dep"));
            s.append(line(3, "bad", "ADJ", "JJ", 2, "amod"));
            for (int i = 4; i < 400; i++) s.append(line(i, "filler", "NOUN", "NN", 1, "dep"));
            s.append(line(400, "good", "ADJ", "JJ", 1, "amod"));
            s.append("\n# text = short\n");
            s.append(line(1, "nice", "ADJ", "JJ", 2, "amod"));
            s.append(line(2, "theory", "NOUN", "NN", 0, "root"));
            s.append(line(3, ".", "PUNCT", ".", 2, "punct"));
            s.append("\n# text = accented\n");
            s.append(line(1, "naïve", "ADJ", "JJ", 2, "amod"));
            s.append(line(2, "theory", "NOUN", "NN", 0, "root"));
            s.append("\n# text = plain\n");
            s.append(line(1, "naive", "ADJ", "JJ", 2, "amod"));
            s.append(line(2, "theory", "NOUN", "NN", 0, "root"));
            s.append("\n# text = two copulas\n");
            s.append(line(1, "theory", "NOUN", "NN", 4, "nsubj"));
            s.append(line(2, "be", "AUX", "VBZ", 4, "cop"));
            s.append(line(3, "be", "AUX", "VBZ", 4, "cop"));
            s.append(line(4, "sound", "ADJ", "JJ", 0, "root"));
            s.append("\n");
            Path corpus = Files.createDirectories(tmp.resolve("corpus"));
            Files.writeString(corpus.resolve("long.conllu"), s.toString());
            MiniIndexFixture.build(tmp.resolve("index"), corpus);
            executor = new BlackLabQueryExecutor(tmp.resolve("index").toString());
        }

        private static String line(int id, String lemma, String upos, String xpos, int head, String deprel) {
            return String.join("\t", String.valueOf(id), lemma, lemma, upos, xpos, "_",
                    String.valueOf(head), deprel, "_", "_") + "\n";
        }

        @AfterAll
        void close() throws IOException {
            if (executor != null) executor.close();
        }

        private void assertSame(String pattern) throws IOException {
            assertTrue(executor.profilesSupported());
            assertEquals(rows(executor.executeSurfaceCollocationsByQuery(pattern, 0.0, ALL)),
                    rows(executor.executeSurfaceCollocations(pattern, 0.0, ALL)), pattern);
        }

        private List<Row> byQuery(String pattern) throws IOException {
            return rows(executor.executeSurfaceCollocationsByQuery(pattern, 0.0, ALL));
        }

        @Test
        @DisplayName("finds a dependent 399 tokens away and nothing from the neighbouring sentence")
        void longSentenceAndBoundary() throws IOException {
            String pattern = "1:[lemma=\"theory\" & xpos=\"NN.*\"] -amod-> 2:[xpos=\"JJ.*\"]";
            List<String> lemmas = byQuery(pattern).stream().map(Row::lemma).toList();
            assertTrue(lemmas.containsAll(List.of("good", "nice")), lemmas.toString());
            assertFalse(lemmas.contains("bad"), lemmas.toString());
            assertSame(pattern);
        }

        @Test
        @DisplayName("lemmas that differ only in accents or case are one collocate, as BlackLab groups them")
        void accentsAreFolded() throws IOException {
            String pattern = "1:[lemma=\"theory\" & xpos=\"NN.*\"] -amod-> 2:[xpos=\"JJ.*\"]";
            assertTrue(byQuery(pattern).stream().anyMatch(r -> r.lemma().startsWith("na") && r.frequency() == 2),
                    byQuery(pattern).toString());
            assertSame(pattern);
        }

        @Test
        @DisplayName("an adjective with two copulas is counted twice, as BlackLab counts one hit per copula")
        void requiredChildIsCountedPerChild() throws IOException {
            String pattern = "2:[xpos=\"JJ.*\"] -nsubj-> 1:[lemma=\"theory\" & xpos=\"NN.*\"] ; -cop-> []";
            assertEquals(List.of(2L), byQuery(pattern).stream().map(Row::frequency).toList());
            assertSame(pattern);
        }
    }

    /** The most frequent NOUN/VERB/ADJ lemmas of the fixture, counted from the CoNLL-U itself. */
    static List<String> topContentLemmas(Path corpus, int n) throws IOException {
        Map<String, Integer> counts = new HashMap<>();
        try (Stream<Path> files = Files.list(corpus)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".conllu")).toList()) {
                for (String line : Files.readAllLines(f)) {
                    String[] c = line.split("\t");
                    if (c.length < 8 || !c[0].matches("\\d+")) continue;
                    if (Set.of("NOUN", "VERB", "ADJ").contains(c[3])) counts.merge(c[2].toLowerCase(), 1, Integer::sum);
                }
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(n).map(Map.Entry::getKey).toList();
    }
}
