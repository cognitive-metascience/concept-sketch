package pl.marcinmilkowski.word_sketch.api;

import com.sun.net.httpserver.HttpExchange;
import pl.marcinmilkowski.word_sketch.terminology.TermCandidate;
import pl.marcinmilkowski.word_sketch.terminology.TermExample;
import pl.marcinmilkowski.word_sketch.terminology.TermExtractor;
import pl.marcinmilkowski.word_sketch.terminology.TermFrame;
import pl.marcinmilkowski.word_sketch.terminology.TermRequest;
import pl.marcinmilkowski.word_sketch.terminology.TermResult;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * HTTP handler for {@code GET /api/terms}: term candidates ranked by nested C-value, with
 * per-frame and per-group counts, dispersion and example sentences. Results of identical
 * requests are kept in a small LRU cache.
 */
class TermHandlers {

    private static final int CACHE_SIZE = 16;
    private static final int MAX_TOP = 2000;

    private final TermExtractor extractor;
    private final Map<TermRequest, TermResult> cache = new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<TermRequest, TermResult> eldest) {
            return size() > CACHE_SIZE;
        }
    };

    TermHandlers(TermExtractor extractor) {
        this.extractor = extractor;
    }

    private record TermEntry(String term, int length, int frequency, int documents, double cValue, double dispersion,
                             Map<String, Integer> frames, Map<String, Integer> groups, List<TermExample> examples) {
        static TermEntry of(TermCandidate c) {
            return new TermEntry(c.term(), c.length(), c.frequency(), c.documents(), c.cValue(), c.dispersion(),
                    c.frameCounts(), c.groupCounts(), c.examples());
        }
    }

    private record TermsResponse(String status, int hits, long millis, List<TermEntry> terms) {}

    /**
     * Parameters: {@code frames} (comma-separated names, default all), {@code stratum} (1-3),
     * {@code minDocs}, {@code top}, {@code group} (metadata column) and {@code includeBackmatter}.
     */
    void handleTerms(HttpExchange exchange) throws IOException {
        TermResult result = result(parseRequest(HttpApiUtils.parseQueryParams(exchange.getRequestURI().getRawQuery())));
        HttpApiUtils.sendJsonResponse(exchange, new TermsResponse("ok", result.hits(), result.millis(),
                result.candidates().stream().map(TermEntry::of).toList()));
    }

    private record FramesResponse(String status, List<TermFrame> frames) {}

    /** {@code GET /api/terms/frames}: name, BCQL, row hint and description of each frame. */
    void handleFrames(HttpExchange exchange) throws IOException {
        HttpApiUtils.sendJsonResponse(exchange, new FramesResponse("ok", extractor.frames()));
    }

    private TermRequest parseRequest(Map<String, String> params) {
        TermRequest request = TermRequest.defaults()
                .withMinDocs(HttpApiUtils.parseIntParam(params, "minDocs", 3))
                .withTop(HttpApiUtils.parseIntParam(params, "top", 200));
        if (request.top() < 1 || request.top() > MAX_TOP) {
            throw new IllegalArgumentException("top must be between 1 and " + MAX_TOP);
        }
        if (params.containsKey("stratum")) {
            int stratum = HttpApiUtils.parseIntParam(params, "stratum", 0);
            if (stratum < 1 || stratum > 3) throw new IllegalArgumentException("stratum must be 1, 2 or 3");
            request = request.withStratum(stratum);
        }
        if (params.containsKey("frames")) {
            Set<String> names = Arrays.stream(params.get("frames").split(",")).map(String::trim)
                    .filter(n -> !n.isEmpty()).collect(Collectors.toSet());
            Set<String> known = extractor.frames().stream().map(TermFrame::name).collect(Collectors.toSet());
            if (!known.containsAll(names)) throw new IllegalArgumentException("Unknown frame; known frames: " + known);
            request = request.withFrames(names);
        }
        if (params.containsKey("group")) request = request.withGroupField(params.get("group"));
        if (Boolean.parseBoolean(params.get("includeBackmatter"))) request = request.withSections(Set.of());
        return request;
    }

    private TermResult result(TermRequest request) throws IOException {
        synchronized (cache) {
            TermResult cached = cache.get(request);
            if (cached != null) return cached;
        }
        TermResult fresh = extractor.extract(request);
        synchronized (cache) {
            cache.put(request, fresh);
        }
        return fresh;
    }
}
