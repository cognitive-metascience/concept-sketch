package pl.marcinmilkowski.word_sketch.query;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("DependencyArc")
class DependencyArcTest {

    private static DependencyArc parse(String pattern) {
        return DependencyArc.parse(pattern).orElseThrow(() -> new AssertionError("not parsed: " + pattern));
    }

    @Test
    @DisplayName("headword as the arc source: lemma, deprel and both POS filters")
    void headwordIsSource() {
        DependencyArc arc = parse("1:[lemma=\"model\" & xpos=\"NN.*\"] -amod-> 2:[xpos=\"JJ.*\"]");
        assertEquals("[lemma=\"model\"]", arc.headwordToken());
        assertTrue(arc.headwordIsSource());
        assertTrue(arc.deprel().matcher("amod").matches());
        assertFalse(arc.deprel().matcher("amod:x").matches());
        assertTrue(DependencyArc.matches(arc.sourceXpos(), "NNS"));
        assertFalse(DependencyArc.matches(arc.sourceXpos(), "VBZ"));
        assertTrue(DependencyArc.matches(arc.targetXpos(), "JJR"));
        assertNull(arc.sourceChildDeprel());
    }

    @Test
    @DisplayName("headword as the arc target, with a required child of the source (predicative adjective)")
    void headwordIsTargetWithSourceChild() {
        DependencyArc arc = parse("2:[xpos=\"JJ.*\"] -nsubj-> 1:[lemma=\"model\" & xpos=\"NN.*\"] ; -cop-> []");
        assertEquals("[lemma=\"model\"]", arc.headwordToken());
        assertFalse(arc.headwordIsSource());
        assertTrue(DependencyArc.matches(arc.sourceXpos(), "JJ"));
        assertTrue(DependencyArc.matches(arc.targetXpos(), "NN"));
        assertTrue(arc.sourceChildDeprel().matcher("cop").matches());
    }

    @Test
    @DisplayName("empty tokens accept any POS; deprels with subtypes and POS alternatives are kept whole")
    void emptyTokensAndAlternatives() {
        DependencyArc any = parse("1:[lemma=\"model\"] -nsubj:pass-> 2:[]");
        assertNull(any.sourceXpos());
        assertNull(any.targetXpos());
        assertTrue(DependencyArc.matches(any.targetXpos(), "anything"));
        assertTrue(any.deprel().matcher("nsubj:pass").matches());
        assertFalse(any.deprel().matcher("nsubj").matches());

        DependencyArc alt = parse("1:[lemma=\"model\" & xpos=\"NN.*\"] -nmod:poss-> 2:[xpos=\"NN.*|PRP.*\"]");
        assertTrue(DependencyArc.matches(alt.targetXpos(), "PRP$"));
        assertTrue(DependencyArc.matches(alt.targetXpos(), "NNP"));
        assertFalse(DependencyArc.matches(alt.targetXpos(), "JJ"));
    }

    @Test
    @DisplayName("POS filters ignore case, as the insensitive xpos annotation does")
    void posIgnoresCase() {
        DependencyArc arc = parse("1:[lemma=\"model\" & xpos=\"NN.*\"] -amod-> 2:[xpos=\"JJ.*\"]");
        assertTrue(DependencyArc.matches(arc.sourceXpos(), "nn"));
    }

    @Test
    @DisplayName("a quoted lemma with regex escapes is passed on unchanged")
    void escapedLemma() {
        DependencyArc arc = parse("1:[lemma=\"c\\+\\+\" & xpos=\"NN.*\"] -amod-> 2:[xpos=\"JJ.*\"]");
        assertEquals("[lemma=\"c\\+\\+\"]", arc.headwordToken());
    }

    @ParameterizedTest
    @DisplayName("anything beyond one arc with POS filters is left to BlackLab")
    @ValueSource(strings = {
            "1:[lemma=\"model\"] [xpos=\"JJ.*\"]",
            "1:[lemma=\"model\"] -amod-> 2:[lemma=\"big\"]",
            "1:[lemma=\"model\"] -amod-> 2:[word=\"big\"]",
            "1:[lemma=\"model\"] -amod-> 2:[xpos!=\"JJ\"]",
            "1:[lemma=\"model\" & word=\"models\"] -amod-> 2:[]",
            "1:[lemma=\"model\"] !-amod-> 2:[]",
            "1:[lemma=\"model\"] -amod-> 2:[] ; -det-> 3:[]",
            "1:[lemma=\"model\"] -amod-> 2:[] within <s/>",
            "1:[xpos=\"NN.*\"] -amod-> 2:[xpos=\"JJ.*\"]",
            "2:[lemma=\"model\"] -amod-> 1:[xpos=\"JJ.*\"]",
            "1:[lemma=\"model\"] -amod|nmod-> 2:[]",
            "1:[lemma=\"model\"] -.*-> 2:[]",
            "1:[lemma=\"model\"] ^--> 2:[]",
    })
    void unsupported(String pattern) {
        assertTrue(DependencyArc.parse(pattern).isEmpty(), pattern);
    }
}
