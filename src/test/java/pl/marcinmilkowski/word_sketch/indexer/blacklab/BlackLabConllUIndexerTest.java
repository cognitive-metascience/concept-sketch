package pl.marcinmilkowski.word_sketch.indexer.blacklab;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pl.marcinmilkowski.word_sketch.testsupport.MiniIndexFixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link BlackLabConllUIndexer}, using the {@code conllu-deps} format from the
 * project root and plain {@code .conllu} input.
 */
@DisplayName("BlackLabConllUIndexer")
class BlackLabConllUIndexerTest {

    private static final String FORMAT_NAME = MiniIndexFixture.FORMAT_NAME;
    private static final String FORMAT_DIR = System.getProperty("user.dir");

    private static final String MINIMAL_CONLLU =
            "# sent_id = 1\n" +
            "1\tThe\tthe\tDET\tDT\t_\t2\tdet\t_\t_\n" +
            "2\ttheory\ttheory\tNOUN\tNN\t_\t4\tnsubj\t_\t_\n" +
            "3\tis\tbe\tAUX\tVBZ\t_\t4\tcop\t_\t_\n" +
            "4\tcorrect\tcorrect\tADJ\tJJ\t_\t0\troot\t_\t_\n" +
            "\n" +
            "# sent_id = 2\n" +
            "1\tA\ta\tDET\tDT\t_\t2\tdet\t_\t_\n" +
            "2\tmodel\tmodel\tNOUN\tNN\t_\t3\tnsubj\t_\t_\n" +
            "3\texplains\texplain\tVERB\tVBZ\t_\t0\troot\t_\t_\n" +
            "\n";

    @Test
    @DisplayName("indexes a directory of .conllu files and reports document and token counts")
    void indexDirectory_countsAreCorrect(@TempDir Path tmp) throws IOException {
        Path indexDir = tmp.resolve("index");

        MiniIndexFixture.Built built = MiniIndexFixture.build(indexDir);

        assertEquals(3, built.documents(), "one document per .conllu file");
        assertEquals(108, built.tokens(), "token count of the mini-corpus");
        assertEquals(0, built.errors(), "no indexing errors");
        assertTrue(indexDir.toFile().list() != null && indexDir.toFile().list().length > 0,
                "Index directory must be non-empty after indexing");
    }

    @Test
    @DisplayName("indexes a single plain .conllu file")
    void indexSingleFile_countsAreCorrect(@TempDir Path tmp) throws IOException {
        Path conlluFile = tmp.resolve("mini.conllu");
        Files.writeString(conlluFile, MINIMAL_CONLLU);

        try (BlackLabConllUIndexer indexer =
                     new BlackLabConllUIndexer(tmp.resolve("index").toString(), FORMAT_NAME, FORMAT_DIR)) {
            indexer.indexFile(conlluFile.toString());

            assertEquals(1, indexer.getDocumentCount(), "one document");
            assertEquals(7, indexer.getTokenCount(), "4 + 3 tokens");
            assertEquals(0, indexer.getErrorCount(), "no indexing errors");
        }
    }

    @Test
    @DisplayName("creates index directory when it does not exist yet")
    void constructor_createsIndexDirectory(@TempDir Path tmp) throws IOException {
        Path newIndex = tmp.resolve("new-index");
        assertFalse(newIndex.toFile().exists(), "precondition: directory must not exist");

        try (BlackLabConllUIndexer indexer =
                     new BlackLabConllUIndexer(newIndex.toString(), FORMAT_NAME, FORMAT_DIR)) {
            assertTrue(newIndex.toFile().exists(), "Constructor must create the index directory");
        }
    }

    @Test
    @DisplayName("throws IOException when input file does not exist")
    void indexFile_missingPath_throwsIOException(@TempDir Path tmp) throws IOException {
        try (BlackLabConllUIndexer indexer =
                     new BlackLabConllUIndexer(tmp.resolve("index").toString(), FORMAT_NAME, FORMAT_DIR)) {
            assertThrows(IOException.class,
                    () -> indexer.indexFile(tmp.resolve("nonexistent.conllu").toString()),
                    "indexFile must throw IOException for a missing path");
        }
    }

    @Test
    @DisplayName("getTokenCount returns 0 before any documents are indexed")
    void tokenCount_initiallyZero(@TempDir Path tmp) throws IOException {
        try (BlackLabConllUIndexer indexer =
                     new BlackLabConllUIndexer(tmp.resolve("index").toString(), FORMAT_NAME, FORMAT_DIR)) {
            assertEquals(0, indexer.getTokenCount(), "Token count must start at zero");
        }
    }
}
