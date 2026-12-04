package pl.marcinmilkowski.word_sketch.terminology;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The term span is the contiguous run of tokens ending at the head whose members all
 * descend from the head through {@code compound}/{@code amod} arcs (NOUN, PROPN, ADJ or VERB).
 * Modifiers keep their lower-cased surface form; the head is its lower-cased lemma.
 */
@DisplayName("TermSpanBuilder")
class TermSpanBuilderTest {

    private static TermToken t(int id, String word, String lemma, String upos, String deprel, int head) {
        return new TermToken(id, word, lemma, upos, deprel, head);
    }

    @Test
    @DisplayName("compound chain: drift -> diffusion -> model")
    void compoundChain() {
        List<TermToken> s = List.of(
                t(1, "The", "the", "DET", "det", 4),
                t(2, "drift", "drift", "NOUN", "compound", 3),
                t(3, "diffusion", "diffusion", "NOUN", "compound", 4),
                t(4, "model", "model", "NOUN", "nsubj", 5));
        assertEquals("drift diffusion model", TermSpanBuilder.span(s, 4));
    }

    @Test
    @DisplayName("modifiers keep their surface form, the head is lemmatised")
    void surfaceModifiersLemmaHead() {
        List<TermToken> s = List.of(
                t(1, "We", "we", "PRON", "nsubj", 2),
                t(2, "used", "use", "VERB", "root", 0),
                t(3, "competing", "compete", "VERB", "amod", 5),
                t(4, "accumulator", "accumulator", "NOUN", "compound", 5),
                t(5, "models", "model", "NOUN", "obj", 2));
        assertEquals("competing accumulator model", TermSpanBuilder.span(s, 5));
    }

    @Test
    @DisplayName("lower-cases capitalised modifiers")
    void lowerCase() {
        List<TermToken> s = List.of(
                t(1, "Bayesian", "Bayesian", "ADJ", "amod", 3),
                t(2, "brain", "brain", "NOUN", "compound", 3),
                t(3, "Hypothesis", "Hypothesis", "NOUN", "nsubj", 0));
        assertEquals("bayesian brain hypothesis", TermSpanBuilder.span(s, 3));
    }

    @Test
    @DisplayName("a possessor and its parenthesis are not part of the span")
    void possessorExcluded() {
        List<TermToken> s = List.of(
                t(1, "Craver", "Craver", "PROPN", "nmod:poss", 7),
                t(2, "'s", "'s", "PART", "case", 1),
                t(3, "(", "(", "PUNCT", "punct", 4),
                t(4, "2007", "2007", "NUM", "appos", 1),
                t(5, ")", ")", "PUNCT", "punct", 4),
                t(6, "mechanism", "mechanism", "NOUN", "compound", 7),
                t(7, "sketch", "sketch", "NOUN", "nsubj", 9));
        assertEquals("mechanism sketch", TermSpanBuilder.span(s, 7));
    }

    @Test
    @DisplayName("the run stops at the first token that is not a member (here a comma)")
    void contiguous() {
        List<TermToken> s = List.of(
                t(1, "a", "a", "DET", "det", 5),
                t(2, "cognitive", "cognitive", "ADJ", "amod", 5),
                t(3, ",", ",", "PUNCT", "punct", 4),
                t(4, "neural", "neural", "ADJ", "amod", 5),
                t(5, "model", "model", "NOUN", "obl", 0));
        assertEquals("neural model", TermSpanBuilder.span(s, 5));
    }

    @Test
    @DisplayName("an adjacent noun attached elsewhere is not a modifier")
    void notDescendant() {
        List<TermToken> s = List.of(
                t(1, "fitted", "fit", "VERB", "root", 0),
                t(2, "data", "data", "NOUN", "obj", 1),
                t(3, "models", "model", "NOUN", "obl", 1));
        assertEquals("model", TermSpanBuilder.span(s, 3));
    }

    @Test
    @DisplayName("only tokens before the head count; the head alone when nothing qualifies")
    void headOnly() {
        List<TermToken> s = List.of(
                t(1, "This", "this", "DET", "det", 2),
                t(2, "framework", "framework", "NOUN", "nsubj", 3),
                t(3, "predicts", "predict", "VERB", "root", 0));
        assertEquals("framework", TermSpanBuilder.span(s, 2));
    }
}
