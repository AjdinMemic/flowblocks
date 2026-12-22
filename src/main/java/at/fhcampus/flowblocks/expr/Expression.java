package at.fhcampus.flowblocks.expr;

/**
 * A parsed expression. Create with {@link Expressions#parse(String)}.
 *
 * <p>The language is deliberately small and safe: it can only read record fields and call
 * whitelisted functions. It cannot call Java methods, so user-written rules cannot run arbitrary code.
 */
@FunctionalInterface
public interface Expression {

    Object eval(Env env);

    /** Evaluates a condition; anything other than true/false is an error. */
    default boolean test(Env env) {
        Object v = eval(env);
        if (v instanceof Boolean b) {
            return b;
        }
        throw new ExpressionException("condition must be true or false, got '" + v + "'", 0);
    }
}
