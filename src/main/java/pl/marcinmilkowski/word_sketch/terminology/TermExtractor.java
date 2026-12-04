package pl.marcinmilkowski.word_sketch.terminology;

import nl.inl.blacklab.exceptions.InvalidQuery;
import nl.inl.blacklab.forwardindex.AnnotationForwardIndex;
import nl.inl.blacklab.queryParser.corpusql.BcqlQueryLanguageParser;
import nl.inl.blacklab.search.BlackLabIndex;
import nl.inl.blacklab.search.lucene.BLSpanQuery;
import nl.inl.blacklab.search.results.hits.Hits;
import pl.marcinmilkowski.word_sketch.query.BcqlSyntaxException;
import pl.marcinmilkowski.word_sketch.utils.BcqlLabels;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Extracts and ranks terms. Each frame's hits give head nouns (capture {@code 2:}); the noun
 * phrase to the left of each head is rebuilt from the parse by {@link TermSpanBuilder}; the
 * occurrences are scored by {@link CValueScorer} and their spread over the groups of the
 * article metadata by {@link DispersionScorer}.
 */
public final class TermExtractor {

    private static final int WINDOW = 12;
    private static final int MAX_EXAMPLES = 3;

    private final BlackLabIndex index;
    private final List<TermFrame> frames;
    private final ArticleMetadata metadata;
    private final AnnotationForwardIndex word;
    private final AnnotationForwardIndex lemma;
    private final AnnotationForwardIndex pos;
    private final AnnotationForwardIndex deprel;
    private final AnnotationForwardIndex head;
    private final AnnotationForwardIndex wordnum;

    /** @param metadata article metadata for groups and dispersion; null when there is none */
    public TermExtractor(BlackLabIndex index, List<TermFrame> frames, ArticleMetadata metadata) {
        this.index = index;
        this.frames = frames;
        this.metadata = metadata;
        this.word = forwardIndex("word");
        this.lemma = forwardIndex("lemma");
        this.pos = forwardIndex("pos");
        this.deprel = forwardIndex("deprel");
        this.head = forwardIndex("head");
        this.wordnum = forwardIndex("wordnum");
    }

    /** The frames this extractor can run. */
    public List<TermFrame> frames() {
        return frames;
    }

    private AnnotationForwardIndex forwardIndex(String annotation) {
        return index.forwardIndex(index.mainAnnotatedField().annotation(annotation));
    }

    /** Runs the selected frames, scores the head-noun phrases and returns the top candidates. */
    public TermResult extract(TermRequest request) throws IOException {
        long started = System.currentTimeMillis();
        List<TermOccurrence> occurrences = new ArrayList<>();
        Map<String, List<TermExample>> examples = new HashMap<>();
        Map<Integer, String> files = new HashMap<>();
        int hits = 0;
        for (TermFrame frame : frames) {
            if (!request.frames().isEmpty() && !request.frames().contains(frame.name())) continue;
            hits += collect(frame, request, occurrences, examples, files);
        }
        List<TermCandidate> scored = new CValueScorer(request.minDocs()).score(occurrences);
        Map<String, Long> groupTokens = metadata == null ? Map.of() : metadata.tokensBy(request.groupField());
        List<TermCandidate> ranked = request.stratum() == null
                ? CValueScorer.fuse(CValueScorer.byStratum(scored))
                : CValueScorer.byStratum(scored).get(request.stratum());
        List<TermCandidate> top = ranked.stream().limit(request.top())
                .map(c -> c.withDispersion(DispersionScorer.normalizedEntropy(c.groupCounts(), groupTokens))
                        .withExamples(examples.getOrDefault(c.term(), List.of())))
                .toList();
        return new TermResult(top, hits, System.currentTimeMillis() - started);
    }

    /** Adds the occurrences and examples of one frame; returns its number of hits. */
    private int collect(TermFrame frame, TermRequest request, List<TermOccurrence> occurrences,
                        Map<String, List<TermExample>> examples, Map<Integer, String> files) throws IOException {
        Hits hits = search(query(frame, request.sections()));
        long total = hits.size(); // the capture definitions are registered while the hits are collected
        int capture = hits.matchInfoDefs().indexOf(BcqlLabels.COLLOCATE);
        if (capture < 0) return 0;
        Set<Long> seen = new HashSet<>();
        Set<String> exampleSentences = new HashSet<>();
        for (long i = 0; i < total; i++) {
            int docId = hits.doc(i);
            int headPos = hits.matchInfo(i, capture).getSpanStart();
            if (!seen.add((long) docId << 32 | headPos)) continue;
            Sentence s = sentence(docId, headPos);
            String term = TermSpanBuilder.span(s.tokens.subList(0, s.head + 1), s.tokens.get(s.head).wordnum());
            if (request.stopHeads().contains(term.substring(term.lastIndexOf(' ') + 1))) continue;
            String group = metadata == null ? null : metadata.value(docId, request.groupField());
            occurrences.add(new TermOccurrence(term, frame.name(), docId, group));
            if (exampleSentences.add(docId + ":" + s.start)) {
                String file = files.computeIfAbsent(docId, d -> metadata != null && metadata.file(d) != null
                        ? metadata.file(d) : ArticleMetadata.fileName(index, d));
                TermExample example = new TermExample(file, s.text());
                for (String suffix : suffixes(term)) {
                    List<TermExample> list = examples.computeIfAbsent(suffix, k -> new ArrayList<>());
                    if (list.size() < MAX_EXAMPLES) list.add(example);
                }
            }
        }
        return (int) total;
    }

    private static List<String> suffixes(String term) {
        List<String> out = new ArrayList<>(List.of(term));
        for (int space = term.indexOf(' '); space >= 0; space = term.indexOf(' ', space + 1)) {
            out.add(term.substring(space + 1));
        }
        return out;
    }

    private static String query(TermFrame frame, Set<String> sections) {
        if (sections.isEmpty()) return frame.bcql();
        return "(" + frame.bcql() + ") within <s section=\"" + String.join("|", new TreeSet<>(sections)) + "\"/>";
    }

    private Hits search(String bcql) {
        try {
            BLSpanQuery query = BcqlQueryLanguageParser.parseQuery(BcqlLabels.toBlackLab(bcql))
                    .toQuery(index, index.mainAnnotatedField().name());
            return index.find(query).getHits();
        } catch (InvalidQuery e) {
            throw new BcqlSyntaxException("BCQL parse error: " + e.getMessage(), e);
        }
    }

    /** The sentence tokens around a head noun (up to {@link #WINDOW} on each side), with the head's index. */
    private final class Sentence {
        final List<TermToken> tokens = new ArrayList<>();
        int head;
        int start;

        String text() {
            return String.join(" ", tokens.stream().map(TermToken::word).toList());
        }
    }

    private Sentence sentence(int docId, int headPos) {
        int from = Math.max(0, headPos - WINDOW);
        int to = (int) Math.min(this.word.docLength(docId), headPos + WINDOW + 1L);
        String[][] cols = {read(word, docId, from, to), read(lemma, docId, from, to), read(pos, docId, from, to),
                read(deprel, docId, from, to), read(head, docId, from, to), read(wordnum, docId, from, to)};
        int[] numbers = new int[to - from];
        for (int i = 0; i < numbers.length; i++) numbers[i] = number(cols[5][i]);
        int h = headPos - from;
        int first = h;
        while (first > 0 && numbers[first - 1] > 0 && numbers[first - 1] < numbers[first]) first--;
        int last = h;
        while (last + 1 < numbers.length && numbers[last + 1] > numbers[last]) last++;
        Sentence s = new Sentence();
        for (int i = first; i <= last; i++) {
            s.tokens.add(new TermToken(numbers[i], cols[0][i], cols[1][i], cols[2][i].toUpperCase(Locale.ROOT),
                    cols[3][i], number(cols[4][i])));
        }
        s.head = h - first;
        s.start = from + first;
        return s;
    }

    private static String[] read(AnnotationForwardIndex fi, int docId, int from, int to) {
        int[] ids = fi.retrievePart(docId, from, to);
        String[] values = new String[ids.length];
        for (int i = 0; i < ids.length; i++) values[i] = fi.terms().get(ids[i]);
        return values;
    }

    private static int number(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
