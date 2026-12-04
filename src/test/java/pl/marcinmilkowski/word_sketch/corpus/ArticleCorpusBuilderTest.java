package pl.marcinmilkowski.word_sketch.corpus;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end check of the article converter on a tagged stream of three articles and a
 * directory of three JATS files (one article lacks XML, one XML file lacks an article).
 */
@DisplayName("ArticleCorpusBuilder")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ArticleCorpusBuilderTest {

    /** One output sentence: its comment attributes and its surface text. */
    record Sent(Map<String, String> attrs, String text) {
        String attr(String key) { return attrs.getOrDefault(key, ""); }
    }

    private Path out;
    private ArticleCorpusBuilder.Report report;

    @BeforeAll
    void build(@TempDir Path tmp) throws IOException {
        Path fixture = MiniIndexFixture.fixtureDir("jats");
        out = tmp.resolve("articles");
        report = new ArticleCorpusBuilder(fixture.resolve("xml"))
                .build(fixture.resolve("tagged-stream.conllu"), out);
    }

    private List<Sent> read(String file) throws IOException {
        List<Sent> sents = new ArrayList<>();
        Map<String, String> attrs = new LinkedHashMap<>();
        List<String> words = new ArrayList<>();
        for (String line : Files.readAllLines(out.resolve(file))) {
            if (line.isBlank()) {
                if (!words.isEmpty()) sents.add(new Sent(attrs, String.join(" ", words)));
                attrs = new LinkedHashMap<>();
                words = new ArrayList<>();
            } else if (line.startsWith("#")) {
                String[] kv = line.substring(1).split("=", 2);
                attrs.put(kv[0].trim(), kv[1].trim());
            } else {
                words.add(line.split("\t")[1]);
            }
        }
        return sents;
    }

    @Test
    @DisplayName("report: three articles, two matched to XML (one title split over two sentences), one of each side unmatched")
    void report() {
        assertEquals(3, report.articles());
        assertEquals(2, report.matched());
        assertEquals(List.of("An Article Without XML"), report.unmatchedTitles());
        assertEquals(List.of("fpsyg-09-00003"), report.unusedXml());
    }

    @Test
    @DisplayName("one file per article, named after the XML file; plus an articles.tsv table")
    void files() {
        assertTrue(Files.exists(out.resolve("fpsyg-09-00001.conllu")));
        assertTrue(Files.exists(out.resolve("fpsyg-09-00002.conllu")));
        assertTrue(Files.exists(out.resolve("unmatched-000003.conllu")));
        assertTrue(Files.exists(out.resolve("articles.tsv")));
    }

    @Test
    @DisplayName("keeps prose only: drops header, headings, markers, the specialty note, formula placeholders, references and categories")
    void keptSentences() throws IOException {
        assertEquals(List.of(
                        "The model predicts errors.", "Models matter.", "The model predicts errors.",
                        "We fitted the model.", "It fits.", "The model is incomplete.",
                        "No conflict.", "We thank the reviewers."),
                read("fpsyg-09-00001.conllu").stream().map(Sent::text).toList());
    }

    @Test
    @DisplayName("each sentence carries its section class and innermost heading")
    void sections() throws IOException {
        List<Sent> s = read("fpsyg-09-00001.conllu");
        List<String> got = s.stream().map(x -> x.attr("section") + "/" + x.attr("heading")).toList();
        assertEquals(List.of(
                "abstract/Abstract", "intro/Introduction", "intro/The Drift Model",
                "methods/Participants", "results/Results", "discussion/General Discussion",
                "backmatter/Conflict of Interest Statement", "backmatter/Acknowledgments"), got);
    }

    @Test
    @DisplayName("each sentence carries the article metadata; no # text or # sent_id")
    void metadata() throws IOException {
        Sent first = read("fpsyg-09-00001.conllu").get(0);
        assertEquals("Cognition", first.attr("specialty"));
        assertEquals("2018", first.attr("year"));
        assertEquals("Original Research", first.attr("category"));
        assertFalse(first.attrs().containsKey("text"));
        assertFalse(first.attrs().containsKey("sent_id"));
    }

    @Test
    @DisplayName("unsectioned article: the abstract ends where the JATS abstract text ends; header fields, licence lines and a long funding block before the title are skipped")
    void unsectioned() throws IOException {
        List<Sent> s = read("fpsyg-09-00002.conllu");
        assertEquals(List.of("abstract/Abstract:Toy models mislead.", "body/:But they help.",
                        "backmatter/Footnotes:1 See Craver."),
                s.stream().map(x -> x.attr("section") + "/" + x.attr("heading") + ":" + x.text()).toList());
        assertEquals("Theoretical and Philosophical Psychology", s.get(0).attr("specialty"));
    }

    @Test
    @DisplayName("article without XML is kept, with the specialty read from its header")
    void unmatchedArticle() throws IOException {
        List<Sent> s = read("unmatched-000003.conllu");
        assertEquals(List.of("Orphan text here."), s.stream().map(Sent::text).toList());
        assertEquals("body", s.get(0).attr("section"));
        assertEquals("Cognition", s.get(0).attr("specialty"));
    }
}
