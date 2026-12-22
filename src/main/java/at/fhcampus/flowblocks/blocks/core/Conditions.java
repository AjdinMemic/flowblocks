package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.expr.Env;
import at.fhcampus.flowblocks.expr.ExpressionException;
import at.fhcampus.flowblocks.expr.Expressions;

/** Evaluates a condition on the run variables, e.g. {@code dunnings > reviewLimit}. Lists compare by size. */
final class Conditions {

    private Conditions() {
    }

    static boolean test(StepContext ctx, String source, String what) {
        String resolved = ctx.resolve(source);
        try {
            return Expressions.parse(resolved).test(Env.ofVariables(ctx.variables(), ctx.today()));
        } catch (ExpressionException e) {
            throw new IllegalArgumentException(what + " '" + resolved + "': " + e.getMessage(), e);
        }
    }
}
