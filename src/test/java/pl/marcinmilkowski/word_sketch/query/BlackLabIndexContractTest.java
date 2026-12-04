package pl.marcinmilkowski.word_sketch.query;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pl.marcinmilkowski.word_sketch.model.sketch.BcqlPage;
import pl.marcinmilkowski.word_sketch.model.sketch.CollocateResult;
import pl.marcinmilkowski.word_sketch.utils.LogDiceUtils;
import pl.marcinmilkowski.word_sketch.model.sketch.WordSketchResult;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract between ConceptSketch and the BlackLab engine, checked on a real index built
 * from the CoNLL-U fixture in {@code src/test/resources/fixtures/mini-corpus/}.
 *
 * <p>Every expected number comes from the fixture's README (counted by script from the
 * CoNLL-U, not from BlackLab), so the tests hold for any BlackLab version that indexes the
 * dependency trees faithfully. They go through the project's own classes only; a BlackLab
 * upgrade must leave them green without edits.</p>
 */
@DisplayName("BlackLab index contract (fixture corpus)")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BlackLabIndexContractTest {

    private MiniIndexFixture.Built built;
    private BlackLabQueryExecutor executor;

    @BeforeAll
    void buildIndex(@TempDir Path tempDir) throws IOException {
        built = MiniIndexFixture.build(tempDir.resolve("index"));
        executor = new BlackLabQueryExecutor(built.indexDir().toString());
    }

    @AfterAll
    void closeIndex() throws IOException {
        if (executor != null) executor.close();
    }

    private long total(String bcql) throws IOException {
        return executor.executeBcqlPage(bcql, 50, 0).total();
    }

    private static Set<String> lemmas(List<WordSketchResult> results) {
        return results.stream().map(WordSketchResult::lemma).collect(Collectors.toSet());
    }

    @Nested
    @DisplayName("indexing")
    class Indexing {
        @Test
        @DisplayName("indexes three documents without errors")
        void documentsWithoutErrors() {
            assertEquals(0, built.errors(), "indexing errors");
            assertEquals(3, built.documents(), "documents");
        }

        @Test
        @DisplayName("indexes all 108 tokens")
        void tokenCount() {
            assertEquals(108, built.tokens());
        }
    }

    @Nested
    @DisplayName("token queries")
    class TokenQueries {
        @ParameterizedTest(name = "lemma {0} occurs {1} times")
        @CsvSource({"model, 3", "framework, 2", "theory, 2"})
        void lemmaFrequency(String lemma, long expected) throws IOException {
            assertEquals(expected, executor.getTotalFrequency(lemma));
        }

        @Test
        @DisplayName("BCQL token query counts every occurrence")
        void bcqlTokenQuery() throws IOException {
            assertEquals(3, total("[lemma=\"model\"]"));
        }

        @Test
        @DisplayName("snippets carry lemma, xpos and deprel (values stored lower-cased)")
        void snippetAnnotations() throws IOException {
            BcqlPage page = executor.executeBcqlPage("[lemma=\"heuristic\"]", 5, 0);
            assertEquals(1, page.total());
            String xml = page.results().get(0).rawXml();
            assertNotNull(xml);
            assertTrue(xml.contains("lemma=\"heuristic\""), xml);
            assertTrue(xml.contains("xpos=\"nn\""), xml);
            assertTrue(xml.contains("deprel=\"obl\""), xml);
            // head and token id are forward-indexed so phrases can be rebuilt from the tree
            assertTrue(xml.contains("wordnum=\"8\""), xml);
            assertTrue(xml.contains("head=\"5\""), xml);
        }

        @Test
        @DisplayName("sentences are indexed as <s> spans")
        void sentenceSpans() throws IOException {
            assertEquals(12, total("<s/>"));
            assertEquals(3, total("[lemma=\"model\"] within <s/>"));
        }
    }

    @Nested
    @DisplayName("paging")
    class Paging {
        @Test
        void pageOfOne() throws IOException {
            BcqlPage page = executor.executeBcqlPage("[lemma=\"model\"]", 1, 1);
            assertEquals(3, page.total());
            assertEquals(1, page.results().size());
        }

        @Test
        void singleItemPagesAreDistinctAndExhaustive() throws IOException {
            Set<String> seen = new java.util.HashSet<>();
            for (int offset = 0; offset < 3; offset++) {
                BcqlPage page = executor.executeBcqlPage("[lemma=\"model\"]", 1, offset);
                assertEquals(3, page.total());
                assertEquals(1, page.results().size());
                CollocateResult r = page.results().get(0);
                seen.add(r.docId() + ":" + r.startOffset());
            }
            assertEquals(3, seen.size());
            BcqlPage past = executor.executeBcqlPage("[lemma=\"model\"]", 1, 3);
            assertEquals(3, past.total());
            assertTrue(past.results().isEmpty());
        }

        @Test
        void withoutCollocateLabelTheLastLemmaOfTheMatchIsReported() throws IOException {
            BcqlPage page = executor.executeBcqlPage("[lemma=\"decision\"] [lemma=\"making\"]", 5, 0);
            assertFalse(page.results().isEmpty());
            page.results().forEach(r -> assertEquals("making", r.collocateLemma()));
        }
    }

    @Nested
    @DisplayName("dependency relations")
    class Relations {
        @ParameterizedTest(name = "{0} matches {1} arcs")
        @CsvSource(delimiter = '|', value = {
                "_ -nsubj-> _                          | 10",
                "_ -obl:agent-> _                      | 1",
                "_ -nmod:poss-> [lemma=\"craver\"]     | 1",
                "[lemma=\"serve\"] -obl-> _            | 2",
                "_ -appos-> [lemma=\"framework\"]      | 1",
        })
        void arcCounts(String bcql, long expected) throws IOException {
            assertEquals(expected, total(bcql.trim()));
        }

        @Test
        @DisplayName("an arc target with an xpos constraint keeps all matches")
        void constrainedArcTarget() throws IOException {
            // BlackLab 4.0/4.1 dropped such matches on large indexes; the query itself must be exact.
            assertEquals(2, total("[lemma=\"serve\"] -obl-> [xpos=\"NN\"]"));
        }

        @Test
        @DisplayName("root relations: one per sentence")
        void roots() throws IOException {
            assertEquals(12, total("^--> _"));
        }

        @Test
        @DisplayName("dependency sketch groups arc targets by lemma")
        void dependencySketch() throws IOException {
            List<WordSketchResult> results = executor.executeDependencyPattern("serve", "obl", 0.0, 20);
            assertEquals(Set.of("heuristic", "index"), lemmas(results));
            results.forEach(r -> assertEquals(1, r.frequency(), r.lemma()));
        }

        @Test
        @DisplayName("dependency sketch scores with the head lemma's corpus frequency")
        void dependencySketchLogDice() throws IOException {
            List<WordSketchResult> results = executor.executeDependencyPattern("serve", "obl", 0.0, 20);
            WordSketchResult heuristic = results.stream()
                    .filter(r -> r.lemma().equals("heuristic")).findFirst().orElseThrow();
            double expected = LogDiceUtils.compute(1,
                    executor.getTotalFrequency("serve"), executor.getTotalFrequency("heuristic"));
            assertEquals(expected, heuristic.logDice(), 1e-9);
        }

        @Test
        @DisplayName("BCQL syntax errors surface as BcqlSyntaxException")
        void syntaxErrorsPropagate() {
            assertThrows(BcqlSyntaxException.class, () -> executor.executeSurfaceCollocations(
                    "1:[lemma=\"serve\"] 2:[", 0.0, 20));
            assertThrows(BcqlSyntaxException.class, () -> executor.executeBcqlPage("[lemma=", 5, 0));
        }

        @Test
        @DisplayName("surface collocations over an arc with a labelled, constrained target")
        void labelledArcCollocations() throws IOException {
            List<WordSketchResult> results = executor.executeSurfaceCollocations(
                    "1:[lemma=\"serve\"] -obl-> 2:[xpos=\"NN.*\"]", 0.0, 20);
            assertEquals(Set.of("heuristic", "index"), lemmas(results));
        }

        @Test
        @DisplayName("labelled arc query reports the collocate lemma per hit")
        void labelledArcConcordance() throws IOException {
            BcqlPage page = executor.executeBcqlPage("1:[lemma=\"serve\"] -obl-> 2:[]", 10, 0);
            Set<String> collocates = page.results().stream()
                    .map(r -> r.collocateLemma())
                    .collect(Collectors.toSet());
            assertEquals(Set.of("heuristic", "index"), collocates);
        }
    }
}
