package pl.marcinmilkowski.word_sketch.terminology;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rebuilds the noun phrase of a head noun from the dependency parse: the contiguous run of
 * tokens ending at the head whose members descend from the head through {@code compound} or
 * {@code amod} arcs. Modifiers keep their lower-cased surface form, the head is its
 * lower-cased lemma.
 */
public final class TermSpanBuilder {

    private static final Set<String> MODIFIER_UPOS = Set.of("NOUN", "PROPN", "ADJ", "VERB");
    private static final Set<String> MODIFIER_DEPRELS = Set.of("compound", "amod");

    private TermSpanBuilder() {}

    /** The term whose head is the token numbered {@code headWordnum}; only tokens left of it can join. */
    public static String span(List<TermToken> sentenceTokens, int headWordnum) {
        int headIndex = indexOf(sentenceTokens, headWordnum);
        Set<Integer> members = new HashSet<>(Set.of(headWordnum));
        int start = headIndex;
        for (int i = headIndex - 1; i >= 0 && isModifier(sentenceTokens.get(i), members); i--) {
            members.add(sentenceTokens.get(i).wordnum());
            start = i;
        }
        StringBuilder term = new StringBuilder();
        for (int i = start; i < headIndex; i++) {
            term.append(sentenceTokens.get(i).word().toLowerCase(Locale.ROOT)).append(' ');
        }
        return term.append(sentenceTokens.get(headIndex).lemma().toLowerCase(Locale.ROOT)).toString();
    }

    private static boolean isModifier(TermToken t, Set<Integer> members) {
        return MODIFIER_UPOS.contains(t.upos().toUpperCase(Locale.ROOT))
                && MODIFIER_DEPRELS.contains(t.deprel())
                && members.contains(t.head());
    }

    private static int indexOf(List<TermToken> tokens, int wordnum) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).wordnum() == wordnum) return i;
        }
        throw new IllegalArgumentException("no token numbered " + wordnum);
    }
}
