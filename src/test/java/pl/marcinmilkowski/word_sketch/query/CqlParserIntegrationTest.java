package pl.marcinmilkowski.word_sketch.query;

import nl.inl.blacklab.queryParser.corpusql.BcqlQueryLanguageParser;
import nl.inl.blacklab.search.textpattern.TextPattern;
import nl.inl.blacklab.exceptions.InvalidQuery;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CqlParserIntegrationTest {

    @Test
    public void testSimplePosPattern() {
        assertDoesNotThrow(() -> {
            TextPattern pattern = BcqlQueryLanguageParser.parseQuery("[pos=\"NN\"]");
            assertNotNull(pattern);
        });
    }

    @Test
    public void testPosAndLemmaSequence() {
        assertDoesNotThrow(() -> {
            TextPattern pattern = BcqlQueryLanguageParser.parseQuery("[pos=\"NN\"] [lemma=\"test\"]");
            assertNotNull(pattern);
        });
    }

    @Test
    public void testQuotedWordFollowedByPos() {
        assertDoesNotThrow(() -> {
            TextPattern pattern = BcqlQueryLanguageParser.parseQuery("\"test\" [pos=\"NN\"]");
            assertNotNull(pattern);
        });
    }

    @Test
    public void testInvalidPatternThrowsInvalidQuery() {
        assertThrows(InvalidQuery.class, () ->
            BcqlQueryLanguageParser.parseQuery("[[[invalid")
        );
    }
}
