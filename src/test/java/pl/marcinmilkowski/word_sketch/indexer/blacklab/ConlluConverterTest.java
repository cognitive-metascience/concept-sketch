package pl.marcinmilkowski.word_sketch.indexer.blacklab;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ConlluConverter")
class ConlluConverterTest {

    // ── helpers ───────────────────────────────────────────────────────────────

    /** Minimal two-sentence CoNLL-U snippet. */
    private static final String TWO_SENTENCES =
            "# sent_id = 1\n" +
            "1\tThe\tthe\tDET\tDT\t_\t2\tdet\t_\t_\n" +
            "2\tcat\tcat\tNOUN\tNN\t_\t3\tnsubj\t_\t_\n" +
            "3\tsits\tsit\tVERB\tVBZ\t_\t0\troot\t_\t_\n" +
            "\n" +
            "# sent_id = 2\n" +
            "1\tA\ta\tDET\tDT\t_\t2\tdet\t_\t_\n" +
            "2\tdog\tdog\tNOUN\tNN\t_\t3\tnsubj\t_\t_\n" +
            "3\truns\trun\tVERB\tVBZ\t_\t0\troot\t_\t_\n" +
            "\n";

    private Path writeInput(Path dir, String content) throws IOException {
        Path input = dir.resolve("input.conllu");
        Files.writeString(input, content);
        return input;
    }

    // ── splitConlluChunks ─────────────────────────────────────────────────────

    @Test
    @DisplayName("splitConlluChunks keeps CoNLL-U token lines and HEAD columns, drops comments")
    void splitKeepsConlluLines(@TempDir Path tmp) throws IOException {
        Path input = writeInput(tmp, TWO_SENTENCES);
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);

        ConlluConverter.ConversionStats result = ConlluConverter.splitConlluChunks(input, outDir, 100);

        assertEquals(2, result.sentences(), "sentences");
        assertEquals(6, result.tokens(), "tokens");
        assertEquals(1, result.chunks(), "chunks");
        String out = Files.readString(outDir.resolve("chunk_000000.conllu"));
        assertFalse(out.contains("#"), "comment lines dropped");
        assertFalse(out.contains("<s>"), "no inline sentence tags in native CoNLL-U");
        assertTrue(out.contains("2\tcat\tcat\tNOUN\tNN\t_\t3\tnsubj\t_\t_\n"), "token line copied with HEAD");
        assertEquals(2, out.split("\n\n", -1).length - 1, "one blank line after each sentence");
    }

    @Test
    @DisplayName("splitConlluChunks rotates chunks at sentence boundaries")
    void splitRotatesChunks(@TempDir Path tmp) throws IOException {
        Path input = writeInput(tmp, TWO_SENTENCES);
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);

        ConlluConverter.ConversionStats result = ConlluConverter.splitConlluChunks(input, outDir, 1);

        assertEquals(2, result.chunks(), "chunks");
        try (var files = Files.list(outDir)) {
            assertEquals(2, files.count(), "two chunk files, no empty third chunk");
        }
        assertTrue(Files.readString(outDir.resolve("chunk_000001.conllu")).startsWith("1\tA\ta"),
            "second chunk starts with the second sentence");
    }

    @Test
    @DisplayName("splitConlluChunks: empty input produces zero counts and no chunk files")
    void splitEmptyInput(@TempDir Path tmp) throws IOException {
        Path input = writeInput(tmp, "");
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);

        ConlluConverter.ConversionStats result = ConlluConverter.splitConlluChunks(input, outDir, 100);

        assertEquals(0, result.sentences(), "sentences");
        assertEquals(0, result.tokens(), "tokens");
        assertEquals(0, result.chunks(), "chunks");
        try (var files = Files.list(outDir)) {
            assertEquals(0, files.count(), "no output files");
        }
    }

    @Test
    @DisplayName("splitConlluChunks: last sentence without trailing blank line is closed and counted")
    void splitSentenceWithoutTrailingBlankLine(@TempDir Path tmp) throws IOException {
        Path input = writeInput(tmp, "1\tcat\tcat\tNOUN\tNN\t_\t0\troot\t_\t_\n");
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);

        ConlluConverter.ConversionStats result = ConlluConverter.splitConlluChunks(input, outDir, 100);

        assertEquals(1, result.sentences(), "sentences");
        assertEquals(1, result.chunks(), "chunks");
        assertTrue(Files.readString(outDir.resolve("chunk_000000.conllu")).endsWith("\n\n"),
            "sentence is terminated by a blank line");
    }

    @Test
    @DisplayName("splitConlluChunks: MWT and empty-node lines are copied but not counted as tokens")
    void splitMwtAndEmptyNodesNotCounted(@TempDir Path tmp) throws IOException {
        String corpus =
                "1-2\tdel\t_\t_\t_\t_\t_\t_\t_\t_\n" +
                "1\tde\tde\tADP\tIN\t_\t3\tcase\t_\t_\n" +
                "2\tel\tel\tDET\tDT\t_\t3\tdet\t_\t_\n" +
                "2.1\tnull\tnull\tNOUN\tNN\t_\t_\t_\t_\t_\n" +
                "3\tgato\tgato\tNOUN\tNN\t_\t0\troot\t_\t_\n" +
                "\n";
        Path input = writeInput(tmp, corpus);
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);

        ConlluConverter.ConversionStats result = ConlluConverter.splitConlluChunks(input, outDir, 100);

        assertEquals(3, result.tokens(), "tokens");
        assertTrue(Files.readString(outDir.resolve("chunk_000000.conllu")).contains("1-2\tdel"),
            "MWT range line kept so the native reader sees it");
    }

    @Test
    @DisplayName("splitConlluChunks: consecutive blank lines do not create phantom sentences")
    void splitConsecutiveBlankLines(@TempDir Path tmp) throws IOException {
        String withExtraBlanks =
                "# sent_id = 1\n" +
                "1\tcat\tcat\tNOUN\tNN\t_\t0\troot\t_\t_\n" +
                "\n" +
                "\n" +
                "# sent_id = 2\n" +
                "1\tdog\tdog\tNOUN\tNN\t_\t0\troot\t_\t_\n" +
                "\n";
        Path input = writeInput(tmp, withExtraBlanks);
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);

        ConlluConverter.ConversionStats result = ConlluConverter.splitConlluChunks(input, outDir, 100);

        assertEquals(2, result.sentences(), "only 2 real sentences, not 3");
        assertEquals(2, result.tokens(), "tokens");
    }
}
