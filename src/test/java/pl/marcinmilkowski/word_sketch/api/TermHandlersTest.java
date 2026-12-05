package pl.marcinmilkowski.word_sketch.api;

import com.fasterxml.jackson.databind.JsonNode;
import nl.inl.blacklab.search.BlackLab;
import nl.inl.blacklab.search.BlackLabIndex;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import pl.marcinmilkowski.word_sketch.terminology.ArticleMetadata;
import pl.marcinmilkowski.word_sketch.terminology.TermExtractor;
import pl.marcinmilkowski.word_sketch.terminology.TermFrameConfig;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link TermHandlers} on the term-corpus fixture index. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TermHandlersTest {

    private BlackLabIndex index;
    private TermHandlers handlers;

    @BeforeAll
    void build(@TempDir Path tmp) throws IOException {
        Path corpus = MiniIndexFixture.fixtureDir("term-corpus");
        index = BlackLab.open(MiniIndexFixture.build(tmp.resolve("index"), corpus).indexDir().toFile());
        handlers = new TermHandlers(new TermExtractor(index, TermFrameConfig.loadDefault().frames(),
                ArticleMetadata.load(corpus.resolve("articles.tsv"), index)));
    }

    @AfterAll
    void close() {
        index.close();
    }

    private JsonNode get(String query) throws Exception {
        MockExchangeFactory.MockExchange ex = new MockExchangeFactory.MockExchange("http://localhost/api/terms?" + query);
        HttpApiUtils.wrapWithErrorHandling(handlers::handleTerms, "test").handle(ex);
        assertEquals(200, ex.statusCode, ex.getResponseBodyAsString());
        return HttpApiUtils.mapper().readTree(ex.getResponseBodyAsString());
    }

    @Test
    void returnsRankedTermsWithFramesGroupsAndExamples() throws Exception {
        JsonNode body = get("minDocs=1&stratum=1");
        assertEquals("ok", body.path("status").asText());
        List<String> terms = new ArrayList<>();
        body.path("terms").forEach(t -> terms.add(t.path("term").asText()));
        assertEquals(List.of("model", "benchmark", "heuristic"), terms);
        JsonNode model = body.path("terms").get(0);
        assertEquals(3, model.path("frequency").asInt());
        assertEquals(3, model.path("frames").path("this").asInt());
        assertEquals(2, model.path("groups").path("Cognition").asInt());
        assertTrue(model.path("examples").size() >= 1);
        assertTrue(model.has("dispersion"));
    }

    @Test
    void frameFilterApplies() throws Exception {
        JsonNode body = get("minDocs=1&frames=as");
        assertEquals(2, body.path("terms").size());
    }

    @Test
    void framesEndpointListsNamesHintsAndDescriptions() throws Exception {
        MockExchangeFactory.MockExchange ex = new MockExchangeFactory.MockExchange("http://localhost/api/terms/frames");
        HttpApiUtils.wrapWithErrorHandling(handlers::handleFrames, "test").handle(ex);
        assertEquals(200, ex.statusCode, ex.getResponseBodyAsString());
        JsonNode frames = HttpApiUtils.mapper().readTree(ex.getResponseBodyAsString()).path("frames");
        List<String> names = new ArrayList<>();
        frames.forEach(f -> names.add(f.path("name").asText()));
        assertEquals(List.of("as", "appos", "poss", "by", "this", "than"), names);
        assertEquals("link", frames.get(0).path("rowHint").asText());
        assertTrue(frames.get(0).path("description").asText().contains("as"));
        assertTrue(frames.get(0).has("bcql"));
    }

    @Test
    void badParametersAreClientErrors() throws Exception {
        for (String query : List.of("frames=nope", "stratum=4", "top=0")) {
            MockExchangeFactory.MockExchange ex = new MockExchangeFactory.MockExchange("http://localhost/api/terms?" + query);
            HttpApiUtils.wrapWithErrorHandling(handlers::handleTerms, "test").handle(ex);
            assertEquals(400, ex.statusCode, query);
        }
    }
}
