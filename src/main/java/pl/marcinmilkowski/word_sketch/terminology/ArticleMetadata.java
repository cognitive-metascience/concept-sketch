package pl.marcinmilkowski.word_sketch.terminology;

import nl.inl.blacklab.search.BlackLabIndex;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.util.Bits;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Article metadata from {@code articles.tsv} (header row, one row per article, first column
 * {@code file}), joined to BlackLab documents by the stored {@code fromInputFile} name, and the
 * token count of each document.
 */
public final class ArticleMetadata {

    private static final String INPUT_FILE_FIELD = "fromInputFile";
    private static final String EXTENSION = ".conllu";

    private final Map<String, Integer> columns = new HashMap<>();
    private final Map<Integer, String[]> rows = new HashMap<>();
    private final Map<Integer, Long> tokens = new HashMap<>();

    private ArticleMetadata() {}

    /** Reads the table and matches its rows to the live documents of {@code index}. */
    public static ArticleMetadata load(Path articlesTsv, BlackLabIndex index) throws IOException {
        List<String> lines = Files.readAllLines(articlesTsv);
        ArticleMetadata meta = new ArticleMetadata();
        String[] header = lines.get(0).split("\t", -1);
        for (int i = 0; i < header.length; i++) meta.columns.put(header[i], i);
        Map<String, String[]> byFile = new HashMap<>();
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) continue;
            String[] row = line.split("\t", -1);
            byFile.put(row[meta.columns.get("file")], row);
        }
        var forwardIndex = index.forwardIndex(index.mainAnnotatedField().mainAnnotation());
        for (LeafReaderContext leaf : index.reader().leaves()) {
            Bits live = leaf.reader().getLiveDocs();
            for (int i = 0; i < leaf.reader().maxDoc(); i++) {
                int docId = leaf.docBase + i;
                String[] row = live != null && !live.get(i) ? null : byFile.get(fileName(index, docId));
                if (row == null) continue;
                meta.rows.put(docId, row);
                meta.tokens.put(docId, forwardIndex.docLength(docId));
            }
        }
        return meta;
    }

    /** Name of the document's input file without directory and {@code .conllu} extension; null for BlackLab's index-metadata document. */
    public static String fileName(BlackLabIndex index, int docId) {
        String path = index.luceneDoc(docId).get(INPUT_FILE_FIELD);
        if (path == null) return null;
        String name = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        return name.endsWith(EXTENSION) ? name.substring(0, name.length() - EXTENSION.length()) : name;
    }

    /** The value of column {@code field} for the document, or null if the document or column is unknown. */
    public String value(int docId, String field) {
        String[] row = rows.get(docId);
        Integer column = columns.get(field);
        return row == null || column == null || column >= row.length ? null : row[column];
    }

    /** The document's file name (the {@code file} column), or null if the document is not in the table. */
    public String file(int docId) {
        return value(docId, "file");
    }

    /** Token totals per value of column {@code field}; documents without a value are left out. */
    public Map<String, Long> tokensBy(String field) {
        Map<String, Long> totals = new HashMap<>();
        tokens.forEach((docId, n) -> {
            String value = value(docId, field);
            if (value != null && !value.isEmpty()) totals.merge(value, n, Long::sum);
        });
        return totals;
    }
}
