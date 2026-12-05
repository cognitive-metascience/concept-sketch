package pl.marcinmilkowski.word_sketch.query;

import nl.inl.blacklab.exceptions.InvalidQuery;
import nl.inl.blacklab.forwardindex.AnnotationForwardIndex;
import nl.inl.blacklab.queryParser.corpusql.BcqlQueryLanguageParser;
import nl.inl.blacklab.search.BlackLabIndex;
import nl.inl.blacklab.search.indexmetadata.Annotation;
import nl.inl.blacklab.search.indexmetadata.MatchSensitivity;
import nl.inl.blacklab.search.lucene.BLSpanQuery;
import nl.inl.blacklab.search.results.hits.Hits;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The dependency neighbourhood of one headword, collected in a single pass over its occurrences
 * and read from the forward index: for every occurrence, its children (relation, lemma, XPOS)
 * and its own head (relation, lemma, XPOS). Any {@link DependencyArc} is then counted from these
 * totals without another search, so a full dependency sketch costs one pass instead of one
 * relation query per grammatical relation.
 *
 * <p>Counts follow BlackLab's relation hits: one per arc, and when the source must also have
 * a child by some relation ({@code ; -cop-> []}), one per such child. Collocates are grouped
 * as BlackLab groups an insensitive lemma, ignoring case and accents. Both ends of an arc lie
 * in one sentence; sentences are recovered from the {@code wordnum} annotation, which
 * restarts at 1.</p>
 */
final class DependencyProfile {

    /** Annotations the pass reads; an index without forward indexes for all of them cannot be profiled. */
    static final List<String> ANNOTATIONS = List.of("lemma", "xpos", "deprel", "head", "wordnum");

    private static final int INITIAL_WINDOW = 128;

    /**
     * Occurrences counted by the headword's XPOS, the relations it governs, and one child.
     * {@code ownChildren} is an id from {@link #childSets}: the relations of all its children.
     */
    private record ChildKey(int ownXpos, int ownChildren, int deprel, int lemma, int xpos) {}

    /** Occurrences counted by the headword's XPOS and relation, and its head with that head's relations. */
    private record HeadKey(int ownXpos, int ownDeprel, int lemma, int xpos, int headChildren) {}

    /** Collocate counts for one arc: lemma (lower case) to arcs, and lemma to XPOS to arcs. */
    record Counts(Map<String, Long> frequencies, Map<String, Map<String, Long>> posCounts) {}

    private final Map<ChildKey, Long> children = new HashMap<>();
    private final Map<HeadKey, Long> heads = new HashMap<>();
    private final Map<List<Integer>, Integer> childSetIds = new HashMap<>();
    private int[][] childSets = new int[16][];
    private final AnnotationForwardIndex lemma;
    private final AnnotationForwardIndex xpos;
    private final AnnotationForwardIndex deprel;

    private DependencyProfile(AnnotationForwardIndex lemma, AnnotationForwardIndex xpos, AnnotationForwardIndex deprel) {
        this.lemma = lemma;
        this.xpos = xpos;
        this.deprel = deprel;
    }

    /** True when every annotation the pass needs has a forward index. */
    static boolean supports(BlackLabIndex index) {
        for (String name : ANNOTATIONS) {
            Annotation a = index.mainAnnotatedField().annotation(name);
            if (a == null || !a.hasForwardIndex()) return false;
        }
        return true;
    }

    /** Collects the profile of every occurrence matched by {@code headwordToken}, e.g. {@code [lemma="model"]}. */
    static DependencyProfile collect(BlackLabIndex index, String headwordToken) {
        Hits hits = find(index, headwordToken);
        AnnotationForwardIndex wordnum = forwardIndex(index, "wordnum");
        AnnotationForwardIndex head = forwardIndex(index, "head");
        DependencyProfile p = new DependencyProfile(
                forwardIndex(index, "lemma"), forwardIndex(index, "xpos"), forwardIndex(index, "deprel"));
        int[] numberOf = numbers(wordnum);
        int[] headOf = numbers(head);
        long total = hits.size();
        for (long i = 0; i < total; i++) {
            p.add(hits.doc(i), (int) hits.start(i), wordnum, head, numberOf, headOf);
        }
        return p;
    }

    /** Counts the collocates of {@code arc}'s headword along the arc. */
    Counts count(DependencyArc arc) {
        Map<String, Long> frequencies = new LinkedHashMap<>();
        Map<String, Map<String, Long>> posCounts = new HashMap<>();
        Map<Integer, Boolean> sourcePos = new HashMap<>();
        Map<Integer, Boolean> targetPos = new HashMap<>();
        Map<Integer, Boolean> relation = new HashMap<>();
        Map<Integer, Integer> sourceChildren = new HashMap<>();
        if (arc.headwordIsSource()) {
            children.forEach((k, n) -> {
                if (test(sourcePos, k.ownXpos(), id -> DependencyArc.matches(arc.sourceXpos(), xpos(id)))
                        && test(relation, k.deprel(), id -> arc.deprel().matcher(deprel.terms().get(id)).matches())
                        && test(targetPos, k.xpos(), id -> DependencyArc.matches(arc.targetXpos(), xpos(id)))) {
                    int times = sourceChildren.computeIfAbsent(k.ownChildren(),
                            id -> requiredChildren(id, arc.sourceChildDeprel()));
                    if (times > 0) add(frequencies, posCounts, k.lemma(), k.xpos(), n * times);
                }
            });
        } else {
            heads.forEach((k, n) -> {
                if (test(targetPos, k.ownXpos(), id -> DependencyArc.matches(arc.targetXpos(), xpos(id)))
                        && test(relation, k.ownDeprel(), id -> arc.deprel().matcher(deprel.terms().get(id)).matches())
                        && test(sourcePos, k.xpos(), id -> DependencyArc.matches(arc.sourceXpos(), xpos(id)))) {
                    int times = sourceChildren.computeIfAbsent(k.headChildren(),
                            id -> requiredChildren(id, arc.sourceChildDeprel()));
                    if (times > 0) add(frequencies, posCounts, k.lemma(), k.xpos(), n * times);
                }
            });
        }
        return new Counts(frequencies, posCounts);
    }

    // ---------------------------------------------------------------------------------------
    // Collection
    // ---------------------------------------------------------------------------------------

    private void add(int doc, int position, AnnotationForwardIndex wordnum, AnnotationForwardIndex head,
                     int[] numberOf, int[] headOf) {
        int docLength = (int) wordnum.docLength(doc);
        int from;
        int[] numbers;
        int first;
        int last;
        for (int window = INITIAL_WINDOW; ; window *= 4) {
            from = Math.max(0, position - window);
            int to = Math.min(docLength, position + window + 1);
            int[] ids = wordnum.retrievePart(doc, from, to);
            numbers = new int[ids.length];
            for (int k = 0; k < ids.length; k++) numbers[k] = numberOf[ids[k]];
            int h = position - from;
            first = h;
            while (first > 0 && numbers[first - 1] > 0 && numbers[first - 1] < numbers[first]) first--;
            last = h;
            while (last + 1 < numbers.length && numbers[last + 1] > numbers[last]) last++;
            boolean openLeft = first == 0 && from > 0;
            boolean openRight = last == numbers.length - 1 && to < docLength;
            if (!openLeft && !openRight) break;
        }
        int start = from + first;
        int end = from + last + 1;
        int own = position - start;
        int[] sentenceNumbers = Arrays.copyOfRange(numbers, first, last + 1);
        int[] headIds = head.retrievePart(doc, start, end);
        int[] relations = deprel.retrievePart(doc, start, end);
        int[] lemmas = lemma.retrievePart(doc, start, end);
        int[] tags = xpos.retrievePart(doc, start, end);
        int[] headNumbers = new int[headIds.length];
        for (int k = 0; k < headIds.length; k++) headNumbers[k] = headOf[headIds[k]];

        int ownNumber = sentenceNumbers[own];
        int ownChildren = childSet(relations, headNumbers, ownNumber);
        for (int q = 0; q < headNumbers.length; q++) {
            if (headNumbers[q] == ownNumber && q != own) {
                children.merge(new ChildKey(tags[own], ownChildren, relations[q], lemmas[q], tags[q]), 1L, Long::sum);
            }
        }
        int headNumber = headNumbers[own];
        if (headNumber > 0 && headNumber != ownNumber) {
            for (int q = 0; q < sentenceNumbers.length; q++) {
                if (sentenceNumbers[q] == headNumber) {
                    int headChildren = childSet(relations, headNumbers, headNumber);
                    heads.merge(new HeadKey(tags[own], relations[own], lemmas[q], tags[q], headChildren), 1L, Long::sum);
                    break;
                }
            }
        }
    }

    /** Id of the relations (one per child, sorted) by which the token numbered {@code number} governs its children. */
    private int childSet(int[] relations, int[] headNumbers, int number) {
        int[] found = new int[headNumbers.length];
        int n = 0;
        for (int q = 0; q < headNumbers.length; q++) {
            if (headNumbers[q] == number) found[n++] = relations[q];
        }
        int[] set = Arrays.stream(found, 0, n).sorted().toArray();
        List<Integer> key = Arrays.stream(set).boxed().toList();
        Integer id = childSetIds.get(key);
        if (id == null) {
            id = childSetIds.size();
            childSetIds.put(key, id);
            if (id == childSets.length) childSets = Arrays.copyOf(childSets, id * 2);
            childSets[id] = set;
        }
        return id;
    }

    // ---------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------

    /** How many hits each arc makes: 1 without a required child, else the number of such children. */
    private int requiredChildren(int childSetId, @Nullable Pattern relation) {
        if (relation == null) return 1;
        int n = 0;
        for (int id : childSets[childSetId]) {
            if (relation.matcher(deprel.terms().get(id)).matches()) n++;
        }
        return n;
    }

    private String xpos(int id) {
        return xpos.terms().get(id);
    }

    private void add(Map<String, Long> frequencies, Map<String, Map<String, Long>> posCounts,
                     int lemmaId, int xposId, long n) {
        String key = MatchSensitivity.INSENSITIVE.desensitize(lemma.terms().get(lemmaId)).toLowerCase();
        if (key.isBlank()) return;
        frequencies.merge(key, n, Long::sum);
        String tag = xpos(xposId);
        if (!tag.isBlank()) posCounts.computeIfAbsent(key, k -> new HashMap<>()).merge(tag, n, Long::sum);
    }

    private static boolean test(Map<Integer, Boolean> memo, int id, java.util.function.IntPredicate predicate) {
        Boolean known = memo.get(id);
        if (known == null) {
            known = predicate.test(id);
            memo.put(id, known);
        }
        return known;
    }

    /** Integer value of every term of a numeric annotation ({@code wordnum}, {@code head}); -1 if not a number. */
    private static int[] numbers(AnnotationForwardIndex fi) {
        int n = fi.terms().numberOfTerms();
        int[] values = new int[n];
        for (int id = 0; id < n; id++) {
            try {
                values[id] = Integer.parseInt(fi.terms().get(id));
            } catch (NumberFormatException e) {
                values[id] = -1;
            }
        }
        return values;
    }

    private static AnnotationForwardIndex forwardIndex(BlackLabIndex index, String annotation) {
        return index.forwardIndex(index.mainAnnotatedField().annotation(annotation));
    }

    private static Hits find(BlackLabIndex index, String token) {
        try {
            BLSpanQuery query = BcqlQueryLanguageParser.parseQuery(token)
                    .toQuery(index, index.mainAnnotatedField().name());
            return index.find(query).getHits();
        } catch (InvalidQuery e) {
            throw new BcqlSyntaxException("BCQL parse error: " + e.getMessage(), e);
        }
    }
}
