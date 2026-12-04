package pl.marcinmilkowski.word_sketch.corpus;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("JatsArticleReader")
class JatsArticleReaderTest {

    private static Path xml(String name) {
        return MiniIndexFixture.fixtureDir("jats").resolve("xml").resolve(name);
    }

    @Test
    @DisplayName("reads identifiers, title, year, category and specialty (section wording)")
    void metadata() throws IOException {
        JatsArticle a = JatsArticleReader.read(xml("fpsyg-09-00001.xml"));
        assertEquals("fpsyg-09-00001", a.id());
        assertEquals("10.3389/fpsyg.2018.00001", a.doi());
        assertEquals("Models of Memory Errors", a.title());
        assertEquals("2018", a.year());
        assertEquals("Original Research", a.category());
        assertEquals("Cognition", a.specialty());
    }

    @Test
    @DisplayName("specialty from the older 'Frontiers in X, a specialty of' wording; year falls back to collection date")
    void olderWording() throws IOException {
        JatsArticle a = JatsArticleReader.read(xml("fpsyg-09-00002.xml"));
        assertEquals("Theoretical and Philosophical Psychology", a.specialty());
        assertEquals("2017", a.year());
        assertEquals("Opinion", a.category());
        assertTrue(a.headings().isEmpty());
        assertEquals("Toy models mislead.", a.abstractText());
    }

    @Test
    @DisplayName("missing categories and specialty give empty strings")
    void missingFields() throws IOException {
        JatsArticle a = JatsArticleReader.read(xml("fpsyg-09-00003.xml"));
        assertEquals("", a.specialty());
        assertEquals("", a.category());
        assertEquals("2018", a.year());
    }

    @Test
    @DisplayName("body section headings in document order, each with its path from the top level")
    void headings() throws IOException {
        List<JatsArticle.Heading> hs = JatsArticleReader.read(xml("fpsyg-09-00001.xml")).headings();
        assertEquals(List.of("Introduction", "The Drift Model", "Experiment 1", "Method", "Participants",
                        "Results", "General Discussion", "Conflict of Interest Statement"),
                hs.stream().map(JatsArticle.Heading::title).toList());
        assertEquals(List.of("Experiment 1", "Method", "Participants"), hs.get(4).path());
        assertEquals("intro", hs.get(1).topSecType());
        assertEquals("", hs.get(2).topSecType());
    }
}
