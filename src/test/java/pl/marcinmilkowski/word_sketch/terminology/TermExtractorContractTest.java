package pl.marcinmilkowski.word_sketch.terminology;

import nl.inl.blacklab.search.BlackLab;
import nl.inl.blacklab.search.BlackLabIndex;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Term extraction on real BlackLab indexes. The frames come from {@code grammars/term_frames.json};
 * each frame is BCQL whose label {@code 2:} marks the head noun of the term.
 */
@DisplayName("TermExtractor on BlackLab indexes")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TermExtractorContractTest {

    private static final List<TermFrame> FRAMES = TermFrameConfig.loadDefault().frames();

    private BlackLabIndex articles;
    private BlackLabIndex mini;
    private ArticleMetadata metadata;

    @BeforeAll
    void build(@TempDir Path tmp) throws IOException {
        Path corpus = MiniIndexFixture.fixtureDir("term-corpus");
        articles = BlackLab.open(MiniIndexFixture.build(tmp.resolve("articles"), corpus).indexDir().toFile());
        metadata = ArticleMetadata.load(corpus.resolve("articles.tsv"), articles);
        mini = BlackLab.open(MiniIndexFixture.build(tmp.resolve("mini"), MiniIndexFixture.corpusDir()).indexDir().toFile());
    }

    @AfterAll
    void close() {
        if (articles != null) articles.close();
        if (mini != null) mini.close();
    }

    private static Map<String, TermCandidate> byTerm(TermResult r) {
        return r.candidates().stream().collect(Collectors.toMap(TermCandidate::term, Function.identity()));
    }

    @Test
    @DisplayName("default frame file: as, appos, poss, by, this, than; with stop heads")
    void frameConfig() {
        TermFrameConfig cfg = TermFrameConfig.loadDefault();
        assertEquals(List.of("as", "appos", "poss", "by", "this", "than"),
                cfg.frames().stream().map(TermFrame::name).toList());
        assertTrue(cfg.stopHeads().contains("study"));
        cfg.frames().forEach(f -> assertTrue(f.bcql().contains("2:"), f.name()));
    }

    @Nested
    @DisplayName("frames on the mini corpus (no sections, no metadata)")
    class Frames {
        private Set<String> terms(String frame) throws IOException {
            TermRequest req = TermRequest.defaults().withFrames(Set.of(frame)).withSections(Set.of()).withMinDocs(1).withStopHeads(Set.of());
            return byTerm(new TermExtractor(mini, FRAMES, null).extract(req)).keySet();
        }

        @Test void as() throws IOException { assertEquals(Set.of("heuristic", "tool", "index"), terms("as")); }
        @Test void appos() throws IOException { assertEquals(Set.of("framework"), terms("appos")); }
        @Test void poss() throws IOException { assertEquals(Set.of("mechanism sketch", "sketch"), terms("poss")); }
        @Test void by() throws IOException { assertEquals(Set.of("taxonomy"), terms("by")); }
        @Test void thisFrame() throws IOException { assertEquals(Set.of("framework", "model"), terms("this")); }
        @Test void than() throws IOException { assertEquals(Set.of("theory"), terms("than")); }
    }

    @Nested
    @DisplayName("article index: sections, metadata, scores")
    class Articles {
        private final TermExtractor extractor = new TermExtractor(articles, FRAMES, metadata);
        private final TermRequest base = TermRequest.defaults().withMinDocs(1).withStopHeads(Set.of());

        @Test
        @DisplayName("back matter is excluded by default and included on request")
        void backMatter() throws IOException {
            assertFalse(byTerm(extractor.extract(base)).containsKey("research"));
            assertTrue(byTerm(extractor.extract(base.withSections(Set.of()))).containsKey("research"));
        }

        @Test
        @DisplayName("nested counts, documents, C-value and frames")
        void scores() throws IOException {
            Map<String, TermCandidate> c = byTerm(extractor.extract(base));
            assertEquals(Set.of("model", "diffusion model", "drift diffusion model", "benchmark", "heuristic"), c.keySet());
            TermCandidate model = c.get("model");
            assertEquals(3, model.frequency());
            assertEquals(3, model.documents());
            assertEquals(2.0, model.cValue(), 1e-9);
            assertEquals(Map.of("this", 3), model.frameCounts());
            assertEquals(1 + Math.log(3), c.get("drift diffusion model").cValue(), 1e-9);
        }

        @Test
        @DisplayName("groups come from articles.tsv; dispersion is rate-normalised over all groups")
        void dispersion() throws IOException {
            assertEquals(Map.of("Cognition", 25L, "Theoretical and Philosophical Psychology", 13L),
                    metadata.tokensBy("specialty"));
            TermCandidate model = byTerm(extractor.extract(base)).get("model");
            assertEquals(Map.of("Cognition", 2, "Theoretical and Philosophical Psychology", 1), model.groupCounts());
            assertEquals(0.9997226475394071, model.dispersion(), 1e-9);
        }

        @Test
        @DisplayName("stop heads remove candidates by head lemma, nested ones included")
        void stopHeads() throws IOException {
            Set<String> terms = byTerm(extractor.extract(base.withStopHeads(Set.of("model")))).keySet();
            assertEquals(Set.of("benchmark", "heuristic"), terms);
        }

        @Test
        @DisplayName("frame filter, stratum filter and top")
        void filters() throws IOException {
            assertEquals(Set.of("benchmark", "heuristic"),
                    byTerm(extractor.extract(base.withFrames(Set.of("as")))).keySet());
            assertEquals(List.of("drift diffusion model"),
                    extractor.extract(base.withStratum(3)).candidates().stream().map(TermCandidate::term).toList());
            assertEquals(2, extractor.extract(base.withTop(2)).candidates().size());
        }

        @Test
        @DisplayName("up to three example sentences per candidate, with their document")
        void examples() throws IOException {
            TermCandidate heuristic = byTerm(extractor.extract(base)).get("heuristic");
            assertEquals(1, heuristic.examples().size());
            TermExample ex = heuristic.examples().get(0);
            assertEquals("fpsyg-09-00003", ex.document());
            assertTrue(ex.text().contains("as a heuristic"), ex.text());
            assertTrue(byTerm(extractor.extract(base)).get("model").examples().size() <= 3);
        }
    }
}
