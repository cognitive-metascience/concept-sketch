package pl.marcinmilkowski.word_sketch;

import nl.inl.blacklab.search.BlackLab;
import nl.inl.blacklab.search.BlackLabIndex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.marcinmilkowski.word_sketch.api.WordSketchApiServer;
import pl.marcinmilkowski.word_sketch.config.GrammarConfig;
import pl.marcinmilkowski.word_sketch.config.GrammarConfigLoader;
import pl.marcinmilkowski.word_sketch.corpus.ArticleCorpusBuilder;
import pl.marcinmilkowski.word_sketch.exploration.spi.ExplorationService;
import pl.marcinmilkowski.word_sketch.exploration.SemanticFieldExplorer;
import pl.marcinmilkowski.word_sketch.indexer.blacklab.BlackLabConllUIndexer;
import pl.marcinmilkowski.word_sketch.indexer.blacklab.ConlluConverter;
import pl.marcinmilkowski.word_sketch.query.BlackLabQueryExecutor;
import pl.marcinmilkowski.word_sketch.query.QueryExecutor;
import pl.marcinmilkowski.word_sketch.terminology.ArticleMetadata;
import pl.marcinmilkowski.word_sketch.terminology.TermCandidate;
import pl.marcinmilkowski.word_sketch.terminology.TermExtractor;
import pl.marcinmilkowski.word_sketch.terminology.TermFrameConfig;
import pl.marcinmilkowski.word_sketch.terminology.TermRequest;
import pl.marcinmilkowski.word_sketch.terminology.TermResult;


import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Main entry point for ConceptSketch using BlackLab backend.
 *
 * BlackLab provides native CoNLL-U dependency indexing and CQL query support.
 *
 * Commands:
 *   build-articles --conllu tagged.conllu --xml-dir jats/ --output articles/
 *   blacklab-index --input corpus.conllu --output data/index/
 *   blacklab-query --index data/index/ --lemma theory --deprel amod
 *   terms --index data/index/ --out terms.tsv
 *   server --index data/index/ --port 8080 [--articles articles.tsv]
 */
public class Main {

    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        if (args.length == 0) {
            showUsage();
            return;
        }

        try {
            String command = args[0].toLowerCase();

            switch (command) {
                case "build-articles":
                    handleBuildArticlesCommand(args);
                    break;
                case "blacklab-index":
                    handleBlackLabIndexCommand(args);
                    break;
                case "blacklab-query":
                    handleBlackLabQueryCommand(args);
                    break;
                case "terms":
                    handleTermsCommand(args);
                    break;
                case "server":
                    handleBlackLabServerCommand(args);
                    break;
                case "help":
                    showUsage();
                    break;
                default:
                    logger.error("Unknown command: {}", command);
                    showUsage();
            }
        } catch (Exception e) {
            logger.error("Application error", e);
            System.err.println("Error: " + e.getMessage());
            System.err.println("Use 'help' command for usage information.");
        }
    }

    private static void showUsage() {
        System.out.print("""
            Usage: java -jar concept-sketch.jar <command> [options]

            Commands:
              build-articles --conllu <tagged.conllu> --xml-dir <jats-dir> --output <dir>
                  Split a tagged article stream into one CoNLL-U file per article, with
                  section and metadata from the JATS originals as sentence comments;
                  writes <dir>/articles.tsv. Index <dir> with blacklab-index.

              blacklab-index --input <file.conllu|chunk-dir> --output <index-dir>
                  Index a CoNLL-U file with BlackLab
                  Options:
                    --format-dir <dir> Directory with the .blf.yaml files (default: .)
                    --chunk-dir <dir>  Keep chunk files here instead of a temp dir

              blacklab-query --index <dir> --lemma <word> [--deprel <rel>]
                  Query the index for collocations
                  Options:
                    --deprel <rel>   Dependency relation (e.g., amod, nsubj, obj)
                    --min-logdice <n>  Minimum logDice score (default: 0)
                    --limit <n>      Max results (default: 20)

              terms --index <dir> --out <terms.tsv> [--articles <articles.tsv>] [--frames as,this]
                  Extract and rank term candidates (frames, nested C-value, dispersion)
                  Options:
                    --articles <file>      Article metadata (default: <index>/articles.tsv if present)
                    --frames <names>       Comma-separated frame names (default: all)
                    --min-docs <n>         Minimum documents per candidate (default: 3)
                    --top <n>              Candidates to write (default: 500)
                    --stratum <1|2|3>      One length stratum only (default: fused list)
                    --group <column>       Metadata column for dispersion (default: specialty)
                    --include-backmatter   Also search acknowledgements, funding and notes

              server --index <dir> [--port <port>] [--articles <articles.tsv>]
                  Start REST API server (also serves /api/terms)

            Examples:
              # Tag corpus with Stanza (Python required)
              python tag_with_stanza.py -i corpus.txt -o corpus.conllu

              # Index CoNLL-U file
              java -jar concept-sketch.jar blacklab-index \\
                --input corpus.conllu --output data/index/

              # Query for adjectival modifiers of 'theory'
              java -jar concept-sketch.jar blacklab-query \\
                --index data/index/ --lemma theory --deprel amod

              # Start API server
              java -jar concept-sketch.jar server \\
                --index data/index/ --port 8080

              # Query API
              curl 'http://localhost:8080/api/sketch/theory?deprel=amod'

            """);
    }

    private static void handleBuildArticlesCommand(String[] args) throws IOException {
        Map<String, String> params = parseCommandArguments(args, "build-articles");
        String conllu = getParam(params, "--conllu");
        String xmlDir = getParam(params, "--xml-dir");
        String output = getParam(params, "--output", "-o");
        if (conllu == null || xmlDir == null || output == null) {
            System.err.println("Error: --conllu, --xml-dir and --output are required");
            return;
        }
        ArticleCorpusBuilder.Report report =
                new ArticleCorpusBuilder(Paths.get(xmlDir)).build(Paths.get(conllu), Paths.get(output));
        System.out.printf("Articles: %d, matched to JATS: %d, without JATS: %d, JATS without article: %d%n",
                report.articles(), report.matched(), report.unmatchedTitles().size(), report.unusedXml().size());
    }

    private static void handleBlackLabIndexCommand(String[] args) throws IOException {
        Map<String, String> params = parseCommandArguments(args, "blacklab-index");
        String inputPath = getParam(params, "--input", "-i");
        String outputPath = getParam(params, "--output", "-o");
        String formatDir = getParam(params, "--format-dir");
        if (formatDir == null) formatDir = ".";
        String chunkDirParam = getParam(params, "--chunk-dir");

        if (inputPath == null || outputPath == null) {
            System.err.println("Error: --input and --output are required");
            System.err.println("Usage: blacklab-index --input corpus.conllu --output index-dir/ "
                + "[--format-dir .] [--chunk-dir dir]");
            return;
        }

        logger.info("=== BlackLab Indexer ===");
        logger.info("Input:      {}", inputPath);
        logger.info("Output:     {}", outputPath);
        logger.info("Format:     {}", FORMAT_DEPS);
        logger.info("Format dir: {}", formatDir);

        Path input = Paths.get(inputPath);
        Path toIndex;
        if (Files.isDirectory(input)) {
            // Already chunked (one file = one BlackLab document): index as is
            logger.info("Input is a directory; indexing its files without conversion");
            toIndex = input;
        } else {
            // Step 1: split into chunk files (BlackLab indexes one file = one document)
            Path chunkDir;
            if (chunkDirParam != null) {
                chunkDir = Files.createDirectories(Paths.get(chunkDirParam));
            } else {
                chunkDir = Files.createTempDirectory("conllu_chunks_");
                Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteRecursively(chunkDir)));
            }
            logger.info("Step 1/2: Splitting CoNLL-U into chunks (10 000 sentences/file) in {}...", chunkDir);
            ConlluConverter.ConversionStats stats = ConlluConverter.splitConlluChunks(input, chunkDir, 10_000);
            logger.info("  → {} sentences, {} tokens in {} chunk files",
                stats.sentences(), stats.tokens(), stats.chunks());
            toIndex = chunkDir;
        }

        // Step 2: Index the chunk directory with BlackLab (registers format from formatDir internally)
        logger.info("Step 2/2: Indexing with BlackLab...");
        try (BlackLabConllUIndexer indexer = new BlackLabConllUIndexer(outputPath, FORMAT_DEPS, formatDir)) {
            indexer.indexFile(toIndex.toString());
        }
    }

    private static final String FORMAT_DEPS = "conllu-deps";

    private static void deleteRecursively(Path dir) {
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder())
                  .map(Path::toFile)
                  .forEach(java.io.File::delete);
        } catch (IOException e) {
            logger.warn("Failed to delete temp directory {}: {}", dir, e.getMessage());
        }
    }

    private static void handleBlackLabQueryCommand(String[] args) throws IOException {
        Map<String, String> params = parseCommandArguments(args, "blacklab-query");
        String indexPath = getParam(params, "--index", "-i");
        String lemma = getParam(params, "--lemma", "-w");
        String deprel = getParam(params, "--deprel");
        double minLogDice = parseDoubleParam(params, "--min-logdice", 0.0);
        int limit = parseIntParam(params, "--limit", 20);

        if (indexPath == null || lemma == null) {
            System.err.println("Error: --index and --lemma are required");
            return;
        }

        logger.info("=== BlackLab Query ===");
        logger.info("Index: {}", indexPath);
        logger.info("Lemma: {}", lemma);
        if (deprel != null) {
            logger.info("Dependency: {}", deprel);
        }
        logger.info("Min logDice: {}", minLogDice);
        logger.info("Limit: {}", limit);

        try (QueryExecutor executor = new BlackLabQueryExecutor(indexPath)) {
            var results = deprel != null
                ? executor.executeDependencyPattern(lemma, deprel, minLogDice, limit)
                : executor.executeCollocations(lemma, "[]", minLogDice, limit);

            if (results.isEmpty()) {
                logger.info("No results found.");
                return;
            }

            logger.info("Results:");
            logger.info("--------");
            for (var result : results) {
                logger.info("  {}: freq={}, logDice={}, relFreq={}",
                    result.lemma(),
                    result.frequency(),
                    String.format("%.2f", result.logDice()),
                    String.format("%.4f", result.relativeFrequency())
                );
            }
        }
    }

    private static void handleTermsCommand(String[] args) throws IOException {
        boolean includeBackmatter = Arrays.asList(args).contains("--include-backmatter");
        String[] valued = Arrays.stream(args).filter(a -> !a.equals("--include-backmatter")).toArray(String[]::new);
        Map<String, String> params = parseCommandArguments(valued, "terms");
        String indexPath = getParam(params, "--index", "-i");
        String out = getParam(params, "--out", "-o");
        if (indexPath == null || out == null) {
            System.err.println("Error: --index and --out are required");
            return;
        }
        TermRequest request = TermRequest.defaults()
                .withMinDocs(parseIntParam(params, "--min-docs", 3))
                .withTop(parseIntParam(params, "--top", 500))
                .withGroupField(getParam(params, "--group") != null ? getParam(params, "--group") : "specialty");
        if (getParam(params, "--stratum") != null) request = request.withStratum(parseIntParam(params, "--stratum", 0));
        if (getParam(params, "--frames") != null) request = request.withFrames(Set.of(getParam(params, "--frames").split(",")));
        if (includeBackmatter) request = request.withSections(Set.of());

        BlackLabIndex index = BlackLab.open(new File(indexPath));
        try {
            TermResult result = termExtractor(index, indexPath, getParam(params, "--articles")).extract(request);
            Files.writeString(Paths.get(out), termsTsv(result.candidates()));
            System.out.printf("%d candidates from %d frame hits in %d ms -> %s%n",
                    result.candidates().size(), result.hits(), result.millis(), out);
        } finally {
            index.close();
        }
    }

    /** Extractor over {@code index}; metadata comes from {@code articles}, else from {@code <index>/articles.tsv} if present. */
    private static TermExtractor termExtractor(BlackLabIndex index, String indexPath, String articles) throws IOException {
        Path tsv = articles != null ? Paths.get(articles) : Paths.get(indexPath, "articles.tsv");
        ArticleMetadata metadata = articles != null || Files.exists(tsv) ? ArticleMetadata.load(tsv, index) : null;
        return new TermExtractor(index, TermFrameConfig.loadDefault().frames(), metadata);
    }

    private static String termsTsv(List<TermCandidate> candidates) {
        List<String> lines = new ArrayList<>(List.of("term\tlength\tfrequency\tdocuments\tcValue\tdispersion\tframes\texample1"));
        for (TermCandidate c : candidates) {
            String frames = c.frameCounts().entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                    .map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining(";"));
            String example = c.examples().isEmpty() ? "" : c.examples().get(0).text().replaceAll("\\s+", " ");
            lines.add(String.join("\t", c.term(), String.valueOf(c.length()), String.valueOf(c.frequency()),
                    String.valueOf(c.documents()), String.format(java.util.Locale.ROOT, "%.4f", c.cValue()),
                    String.format(java.util.Locale.ROOT, "%.4f", c.dispersion()), frames, example));
        }
        return String.join("\n", lines) + "\n";
    }

    private static void handleBlackLabServerCommand(String[] args) throws IOException {
        Map<String, String> params = parseCommandArguments(args, "server");
        String indexPath = getParam(params, "--index", "-i");
        String portVal = getParam(params, "--port", "-p");
        int port = 8080;
        if (portVal != null) {
            try {
                port = Integer.parseInt(portVal);
            } catch (NumberFormatException e) {
                System.err.println("Invalid value for --port: '" + portVal + "' is not a valid integer.");
                System.exit(1);
            }
        }

        if (indexPath == null) {
            System.err.println("Error: --index is required");
            System.err.println("Usage: java -jar concept-sketch.jar server --index <dir> [--port <port>]");
            return;
        }

        logger.info("Starting API server...");
        logger.info("Index: {}", indexPath);
        logger.info("Port: {}", port);

        BlackLabQueryExecutor executor = new BlackLabQueryExecutor(indexPath);

        // Load grammar configuration (required).
        // Override the config path via system property: -Dgrammar.config=path/to/relations.json
        GrammarConfig grammarConfig;
        try {
            grammarConfig = GrammarConfigLoader.createDefaultEnglish();
            logger.info("Loaded grammar config: {}", grammarConfig.version());
        } catch (IllegalArgumentException e) {
            logger.error("Invalid grammar config: {}", e.getMessage());
            System.err.println("Error: invalid grammar config: " + e.getMessage());
            System.err.println("Check the JSON for missing fields, duplicate IDs, or invalid patterns.");
            executor.close();
            return;
        } catch (IllegalStateException e) {
            logger.error("Failed to load grammar config: {}", e.getMessage());
            System.err.println("Error: " + e.getMessage());
            executor.close();
            return;
        }

        // Register the shutdown hook before constructing the server so the executor is
        // always closed even if server construction throws.
        AtomicReference<WordSketchApiServer> serverHolder = new AtomicReference<>();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.info("Shutting down...");
            WordSketchApiServer s = serverHolder.get();
            if (s != null) s.stop();
            try {
                executor.close();
            } catch (IOException e) {
                System.err.println("Warning: failed to close index during shutdown: " + e.getMessage());
            }
        }));

        WordSketchApiServer server = new WordSketchApiServer(executor, new SemanticFieldExplorer(executor, grammarConfig), port, grammarConfig);
        serverHolder.set(server);
        server.enableTerms(termExtractor(executor.index(), indexPath, getParam(params, "--articles")));

        server.start();

        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Parses {@code args[1..]} into a flag→value map. Consecutive pairs of {@code --flag value}
     * are stored as-is; a trailing flag with no value emits a warning and is skipped.
     */
    private static Map<String, String> parseCommandArguments(String[] args, String commandName) {
        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i++) {
            String flag = args[i];
            if (i + 1 < args.length) {
                params.put(flag, args[++i]);
            } else {
                System.err.println("[" + commandName + "] Option '" + flag + "' requires a value but none was provided.");
            }
        }
        return params;
    }

    /** Returns the first non-null value for any of the given keys, or {@code null}. */
    private static String getParam(Map<String, String> params, String... keys) {
        for (String key : keys) {
            if (params.containsKey(key)) return params.get(key);
        }
        return null;
    }

    /** Parses an integer parameter from the map, returning {@code defaultValue} if absent. */
    private static int parseIntParam(Map<String, String> params, String option, int defaultValue) {
        return parseNumericParam(params, option, defaultValue, Integer::parseInt, "integer");
    }

    /** Parses a double parameter from the map, returning {@code defaultValue} if absent. */
    private static double parseDoubleParam(Map<String, String> params, String option, double defaultValue) {
        return parseNumericParam(params, option, defaultValue, Double::parseDouble, "number");
    }

    private static <T> T parseNumericParam(Map<String, String> params, String option, T defaultValue,
            java.util.function.Function<String, T> parser, String typeName) {
        String val = params.get(option);
        if (val == null) return defaultValue;
        try {
            return parser.apply(val);
        } catch (NumberFormatException e) {
            System.err.println("Invalid value for " + option + ": '" + val + "' is not a valid " + typeName + ".");
            System.exit(1);
            throw new AssertionError("unreachable");
        }
    }
}