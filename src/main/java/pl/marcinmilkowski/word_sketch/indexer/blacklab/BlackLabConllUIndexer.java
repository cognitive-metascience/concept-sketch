package pl.marcinmilkowski.word_sketch.indexer.blacklab;

import nl.inl.blacklab.exceptions.DocumentFormatNotFound;
import nl.inl.blacklab.index.DocumentFormats;
import nl.inl.blacklab.search.BlackLab;
import nl.inl.blacklab.search.BlackLabIndexWriter;
import nl.inl.blacklab.index.Indexer;
import nl.inl.blacklab.index.IndexListener;
import nl.inl.blacklab.index.IndexSource;
import nl.inl.blacklab.index.IndexSourceTypeFile;
import nl.inl.blacklab.plugins.FileConverter;
import nl.inl.blacklab.plugins.param.PluginParams;
import nl.inl.util.fileprocessor.FileIterator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * Indexer for CoNLL-U files using BlackLab.
 *
 * <p>Uses BlackLab's Indexer API with the CoNLL-U format configuration. The constructor
 * registers the document format from {@code formatDir} before opening the index, so callers
 * do not need to call {@link DocumentFormats#addConfigFormatsInDirectories} themselves.
 */
public class BlackLabConllUIndexer implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(BlackLabConllUIndexer.class);

    private static final String CONLLU_GLOB = "*.conllu";
    private static final String TSV_CHUNK_GLOB = "*.tsv";

    private final BlackLabIndexWriter indexWriter;
    private final Indexer indexer;
    private final Path indexPath;
    private final AtomicLong documentCount = new AtomicLong(0);
    private final AtomicLong tokenCount = new AtomicLong(0);
    private final AtomicLong errorCount = new AtomicLong(0);

    /**
     * Injection constructor for test subclasses that supply pre-built BlackLab components,
     * allowing unit tests to exercise indexing logic without real file-system I/O.
     * Not for production use — use {@link #BlackLabConllUIndexer(String, String, String)} instead.
     *
     * @param indexPath   logical index path (used only for logging)
     * @param indexWriter pre-built writer (may be a stub or mock)
     * @param indexer     pre-built indexer (may be a stub or mock)
     */
    protected BlackLabConllUIndexer(Path indexPath, BlackLabIndexWriter indexWriter, Indexer indexer) {
        this.indexPath = indexPath;
        this.indexWriter = indexWriter;
        this.indexer = indexer;
    }

    /**
     * Creates an indexer that writes to {@code indexPath} using the named BlackLab format.
     *
     * <p>The format configuration is loaded from {@code formatDir} (typically the working
     * directory, {@code "."}). Calling
     * {@link DocumentFormats#addConfigFormatsInDirectories} before constructing this object
     * is not required — the constructor does it internally.
     *
     * @param indexPath  path to the BlackLab index directory (created if absent)
     * @param formatName name of the BlackLab format to use (e.g. {@code "conllu-sentences"})
     * @param formatDir  directory containing the {@code .blf.yaml} format definition file
     * @throws IOException if the index directory cannot be created or the index cannot be opened
     */
    public BlackLabConllUIndexer(String indexPath, String formatName, String formatDir) throws IOException {
        this.indexPath = Paths.get(indexPath);
        Files.createDirectories(this.indexPath);

        DocumentFormats.addConfigFormatsInDirectories(List.of(new File(formatDir)));

        try {
            this.indexWriter = BlackLab.openForWriting(this.indexPath.toFile(), true, formatName);
            this.indexer = Indexer.create(this.indexWriter, formatName);
            
            // Set up listener for progress reporting
            this.indexer.setListener(new IndexListener() {
                @Override
                public void fileStarted(String name) {
                    logger.info("Indexing: {}", name);
                }

                @Override
                public void fileDone(String name) {
                    documentCount.incrementAndGet();
                    if (documentCount.get() % 1000 == 0) {
                        logger.info("Indexed {} documents...", documentCount.get());
                    }
                }

                @Override
                public void tokensDone(int n) {
                    tokenCount.addAndGet(n);
                }

                @Override
                public boolean errorOccurred(Throwable e, String path, File f) {
                    long errors = errorCount.incrementAndGet();
                    logger.error("Indexing error in {} (error #{}, docs so far: {}, tokens so far: {})",
                        path, errors, documentCount.get(), tokenCount.get(), e);
                    logger.warn("Continuing after error — document/token counts may be understated");
                    return true; // continue indexing
                }
            });
        } catch (DocumentFormatNotFound e) {
            throw new IOException("Failed to create index: " + e.getMessage(), e);
        }
    }

    /**
     * Index a CoNLL-U file or directory path.
     * Both file and directory inputs are supported; directory inputs are recursed automatically
     * and only files matching {@code *.conllu} (or, if there are none, the {@code *.tsv}
     * chunks produced by {@link ConlluConverter}) are indexed.
     */
    public void indexFile(String conlluPath) throws IOException {
        Path path = Paths.get(conlluPath);

        if (!Files.exists(path)) {
            throw new IOException("File not found: " + conlluPath);
        }

        IndexSource source = new IndexSourceTypeFile().get(path.toString(), PluginParams.NONE);
        source.setFileIteratorSettings(new FileIterator.FileIteratorSettings(true, false, globFor(path)));
        indexer.index(source, FileConverter.ExtraConverters.NONE);
    }

    /**
     * File-name glob for {@code path}: any name for a single file; for a directory,
     * {@code *.conllu}, or {@code *.tsv} when the directory holds only the tabular chunks
     * written by {@link ConlluConverter}.
     */
    private static String globFor(Path path) throws IOException {
        if (!Files.isDirectory(path)) {
            return "*";
        }
        try (Stream<Path> files = Files.walk(path)) {
            boolean hasConllu = files.anyMatch(f -> f.getFileName().toString().endsWith(".conllu"));
            return hasConllu ? CONLLU_GLOB : TSV_CHUNK_GLOB;
        }
    }

    @Override
    public void close() throws IOException {
        indexer.close(); // commits segments and writes BlackLab field metadata
        logger.info("Indexing complete! Documents: {}, Tokens: {}, Errors: {}",
                documentCount.get(), tokenCount.get(), errorCount.get());
        if (errorCount.get() > 0) {
            logger.warn("Indexing completed with {} error(s) — document/token counts may be understated",
                errorCount.get());
        }
    }

    public long getDocumentCount() {
        return documentCount.get();
    }

    public long getTokenCount() {
        return tokenCount.get();
    }

    /** Returns the number of documents that failed during indexing. Non-zero means the index may be incomplete. */
    public long getErrorCount() {
        return errorCount.get();
    }
}
