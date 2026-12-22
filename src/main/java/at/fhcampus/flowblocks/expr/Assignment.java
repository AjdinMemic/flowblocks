package at.fhcampus.flowblocks.expr;

/** {@code field = expression}, used in the "then" part of a rule. */
public record Assignment(String field, Expression expression, String source) {
}
