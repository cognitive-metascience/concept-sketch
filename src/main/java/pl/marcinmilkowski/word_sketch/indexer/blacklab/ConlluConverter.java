package pl.marcinmilkowski.word_sketch.indexer.blacklab;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Splits CoNLL-U files into chunk files for BlackLab's native {@code conll-u} reader.
 * Large corpora are split into manageable chunks (one file = one BlackLab document).
 */
public class ConlluConverter {

    private static final Pattern MWT_OR_EMPTY = Pattern.compile("^\\d+-\\d+\t|^\\d+\\.\\d+\t");

    /** Counts returned from {@link #splitConlluChunks}. */
    public record ConversionStats(long sentences, long tokens, long chunks) {}

    private ConlluConverter() {}

    /**
     * Splits a CoNLL-U file into CoNLL-U chunk files of at most {@code sentencesPerChunk}
     * sentences each, for BlackLab's native {@code conll-u} reader (format {@code conllu-deps}),
     * which indexes HEAD/DEPREL as dependency relations and sentences as {@code s} spans.
     *
     * <p>Token lines (including multiword-token ranges) are copied unchanged, so word IDs and
     * HEAD references stay valid within each sentence. Comment lines are dropped: the native
     * reader would otherwise store every {@code # text = ...} line as a sentence attribute.</p>
     *
     * @return {@link ConversionStats} with sentence, token, and chunk-file counts
     */
    public static ConversionStats splitConlluChunks(Path input, Path outputDir, int sentencesPerChunk)
            throws IOException {
        long sentences = 0;
        long tokens = 0;
        long chunks = 0;
        int sentencesInChunk = 0;
        boolean inSentence = false;
        @Nullable BufferedWriter writer = null;
        try (BufferedReader reader = Files.newBufferedReader(input, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("#")) continue;
                if (line.isBlank()) {
                    if (inSentence) {
                        writer.write('\n');
                        sentences++;
                        sentencesInChunk++;
                        inSentence = false;
                        if (sentencesInChunk >= sentencesPerChunk) {
                            writer.close();
                            writer = null;
                            chunks++;
                            sentencesInChunk = 0;
                        }
                    }
                    continue;
                }
                if (writer == null) {
                    writer = Files.newBufferedWriter(
                        outputDir.resolve(String.format("chunk_%06d.conllu", chunks)), StandardCharsets.UTF_8);
                }
                inSentence = true;
                writer.write(line);
                writer.write('\n');
                if (!MWT_OR_EMPTY.matcher(line).find()) tokens++;
            }
            if (inSentence) {
                writer.write('\n');
                sentences++;
            }
        } finally {
            if (writer != null) {
                writer.close();
                chunks++;
            }
        }
        return new ConversionStats(sentences, tokens, chunks);
    }
}
