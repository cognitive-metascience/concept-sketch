package pl.marcinmilkowski.word_sketch.testsupport;

import pl.marcinmilkowski.word_sketch.indexer.blacklab.BlackLabConllUIndexer;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Builds BlackLab indexes from the CoNLL-U fixtures under {@code src/test/resources/fixtures/}:
 * {@code mini-corpus} (three documents, twelve sentences, 108 tokens; expected counts are
 * listed in that directory's README) and {@code article-corpus} (two articles whose sentences
 * carry section and metadata comments, as written by the article converter).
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

    /** Directory holding the mini-corpus fixture. */
    public static Path corpusDir() {
        return fixtureDir("mini-corpus");
    }

    /** Directory holding the named fixture under {@code fixtures/}. */
    public static Path fixtureDir(String name) {
        URL url = MiniIndexFixture.class.getResource("/fixtures/" + name);
        if (url == null) {
            throw new IllegalStateException("fixtures/" + name + " not found on the test classpath");
        }
        try {
            return Paths.get(url.toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Indexes every {@code .conllu} file of the mini-corpus into {@code indexDir}. */
    public static Built build(Path indexDir) throws IOException {
        return build(indexDir, corpusDir());
    }

    /** Indexes every {@code .conllu} file of {@code corpus} into {@code indexDir}. */
    public static Built build(Path indexDir, Path corpus) throws IOException {
        String formatDir = Paths.get(System.getProperty("user.dir")).toString();
        BlackLabConllUIndexer indexer =
                new BlackLabConllUIndexer(indexDir.toString(), FORMAT_NAME, formatDir);
        try {
            indexer.indexFile(corpus.toString());
        } finally {
            indexer.close(); // commits; counts are final only after this
        }
        return new Built(indexDir, indexer.getDocumentCount(), indexer.getTokenCount(),
                indexer.getErrorCount());
    }
}
