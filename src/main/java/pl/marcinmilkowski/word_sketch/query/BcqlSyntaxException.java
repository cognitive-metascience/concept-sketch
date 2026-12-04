package pl.marcinmilkowski.word_sketch.query;

/**
 * A BCQL pattern was rejected by the BlackLab parser. Unlike other
 * {@link IllegalArgumentException}s raised while preparing a query (for example a capture group
 * that is not registered for the pattern), a syntax error cannot be worked around by an
 * alternative query strategy and must reach the caller.
 */
public class BcqlSyntaxException extends IllegalArgumentException {
    public BcqlSyntaxException(String message, Throwable cause) {
        super(message, cause);
    }
}
