package pl.marcinmilkowski.word_sketch.terminology;

import com.fasterxml.jackson.databind.JsonNode;
import pl.marcinmilkowski.word_sketch.utils.JsonUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The term frames and stop heads read from {@code grammars/term_frames.json}. Stop heads are
 * generic nouns of research writing (study, result, data ...) that never name a term.
 */
public final class TermFrameConfig {

    private static final Path DEFAULT_PATH = Path.of("grammars", "term_frames.json");

    private final List<TermFrame> frames;
    private final Set<String> stopHeads;

    private TermFrameConfig(List<TermFrame> frames, Set<String> stopHeads) {
        this.frames = frames;
        this.stopHeads = stopHeads;
    }

    public List<TermFrame> frames() {
        return frames;
    }

    public Set<String> stopHeads() {
        return stopHeads;
    }

    /** Reads the frame file at {@code path}. */
    public static TermFrameConfig load(Path path) throws IOException {
        JsonNode root = JsonUtils.mapper().readTree(path.toFile());
        List<TermFrame> frames = new ArrayList<>();
        for (JsonNode f : root.path("frames")) {
            frames.add(new TermFrame(f.path("name").asText(), f.path("bcql").asText(),
                    f.path("rowHint").asText(), f.path("description").asText()));
        }
        Set<String> stopHeads = new HashSet<>();
        root.path("stopHeads").forEach(n -> stopHeads.add(n.asText()));
        return new TermFrameConfig(List.copyOf(frames), Set.copyOf(stopHeads));
    }

    /** Reads {@code grammars/term_frames.json} relative to the working directory. */
    public static TermFrameConfig loadDefault() {
        try {
            return load(DEFAULT_PATH);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + DEFAULT_PATH.toAbsolutePath() + ": " + e.getMessage(), e);
        }
    }
}
