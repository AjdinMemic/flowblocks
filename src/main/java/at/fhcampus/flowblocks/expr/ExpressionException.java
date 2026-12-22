package at.fhcampus.flowblocks.expr;

/** Syntax or evaluation error in an expression. {@code position} is 1-based, 0 if unknown. */
public class ExpressionException extends RuntimeException {

    private final int position;

    public ExpressionException(String message, int position) {
        super(position > 0 ? "at position " + position + ": " + message : message);
        this.position = position;
    }

    public int position() {
        return position;
    }
}
