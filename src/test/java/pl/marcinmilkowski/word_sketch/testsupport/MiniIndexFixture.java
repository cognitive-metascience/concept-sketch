package pl.marcinmilkowski.word_sketch.testsupport;

import pl.marcinmilkowski.word_sketch.indexer.blacklab.BlackLabConllUIndexer;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Builds a BlackLab index from the hand-checked CoNLL-U fixture in
 * {@code src/test/resources/fixtures/mini-corpus/} (three documents, twelve sentences,
 * 108 tokens; expected counts are listed in that directory's README).
 *
 * <p>The index is built with the project's own {@link BlackLabConllUIndexer} and the
 * {@code conllu-deps} format from the project root, so tests exercise the same path as
 * a production index build.</p>
 */
public final class MiniIndexFixture {

    public static final String FORMAT_NAME = "conllu-deps";

    /** Result of building the fixture index. */
    public record Built(Path indexDir, long documents, long tokens, long errors) {}

    private MiniIndexFixture() {}

    /** Directory holding the fixture CoNLL-U files. */
    public static Path corpusDir() {
        URL url = MiniIndexFixture.class.getResource("/fixtures/mini-corpus");
        if (url == null) {
            throw new IllegalStateException("fixtures/mini-corpus not found on the test classpath");
        }
        try {
            return Paths.get(url.toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Indexes every {@code .conllu} file of the fixture into {@code indexDir}. */
    public static Built build(Path indexDir) throws IOException {
        String formatDir = Paths.get(System.getProperty("user.dir")).toString();
        BlackLabConllUIndexer indexer =
                new BlackLabConllUIndexer(indexDir.toString(), FORMAT_NAME, formatDir);
        try {
            indexer.indexFile(corpusDir().toString());
        } finally {
            indexer.close(); // commits; counts are final only after this
        }
        return new Built(indexDir, indexer.getDocumentCount(), indexer.getTokenCount(),
                indexer.getErrorCount());
    }
}
