package pl.marcinmilkowski.word_sketch.query;

import nl.inl.blacklab.search.BlackLab;
import nl.inl.blacklab.search.BlackLabIndex;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * How article metadata and sections reach the index: the article converter writes them as
 * {@code # key = value} comments before each sentence, and BlackLab's CoNLL-U reader stores
 * them as attributes of the sentence span {@code <s>}. One file is one document.
 */
@DisplayName("Article sections and metadata as sentence attributes")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ArticleSpanContractTest {

    private MiniIndexFixture.Built built;
    private BlackLabQueryExecutor executor;

    @BeforeAll
    void buildIndex(@TempDir Path tempDir) throws IOException {
        built = MiniIndexFixture.build(tempDir.resolve("index"), MiniIndexFixture.fixtureDir("article-corpus"));
        executor = new BlackLabQueryExecutor(built.indexDir().toString());
    }

    @AfterAll
    void closeIndex() throws IOException {
        if (executor != null) executor.close();
    }

    private long total(String bcql) throws IOException {
        return executor.executeBcqlPage(bcql, 50, 0).total();
    }

    @Test
    @DisplayName("one document per article file")
    void documentsPerFile() {
        assertEquals(0, built.errors());
        assertEquals(2, built.documents());
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = ';', value = {
            "<s section=\"methods\"/>                                       ; 1",
            "[lemma=\"model\"] within <s section=\"methods\"/>              ; 1",
            "[lemma=\"model\"] within <s section=\"intro|methods\"/>        ; 2",
            "[lemma=\"model\"] within <s section=\"intro|methods|results|discussion\"/> ; 3",
            "[lemma=\"conflict\"] within <s section=\"backmatter\"/>        ; 1",
            "[lemma=\"model\"] within <s specialty=\"Cognition\"/>          ; 2",
            "[lemma=\"model\"] within <s category=\"Hypothesis and Theory\"/> ; 1",
            "[lemma=\"model\"] within <s year=\"2018\"/>                    ; 3",
            "[lemma=\"model\"] within <s heading=\"General Discussion\"/>   ; 1",
    })
    void sentenceAttributeQueries(String bcql, long expected) throws IOException {
        assertEquals(expected, total(bcql.trim()));
    }

    @Test
    @DisplayName("each document records the file it came from")
    void fromInputFile() {
        try (BlackLabIndex index = BlackLab.open(built.indexDir().toFile())) {
            assertTrue(index.metadataFields().exists("fromInputFile"), index.metadataFields().names().toString());
            Set<String> files = new TreeSet<>();
            for (int doc = 0; doc < index.reader().maxDoc(); doc++) {
                String file = index.luceneDoc(doc).get("fromInputFile");
                if (file != null) files.add(Path.of(file).getFileName().toString());
            }
            assertEquals(Set.of("fpsyg-09-00001.conllu", "fpsyg-09-00002.conllu"), files);
        } catch (Exception e) {
            fail(e);
        }
    }
}
