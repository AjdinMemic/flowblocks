package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.ArrayList;
import java.util.List;

/**
 * A cycle with a guaranteed end: the condition is checked before every round, and the loop may run at most
 * {@code max} times. When the limit is reached and the condition is still false, {@code onLimit} decides.
 */
public final class RepeatUntilBlock implements Block {

    static final int HARD_LIMIT = 10_000;

    private static final BlockSpec SPEC = BlockSpec.container("repeat.until",
            "repeat until {condition}, at most {max} times, then {onLimit}", "control",
            "Repeats the blocks inside until the condition is true, but never more than 'max' times.",
            ParamSpec.expression("condition", true, null, "checked before every round, e.g. total >= 100"),
            ParamSpec.number("max", true, 10, "upper limit of rounds (1-" + HARD_LIMIT + ")"),
            ParamSpec.choice("onLimit", "fail", List.of("fail", "continue"), "when the limit is reached and the condition is still false"),
            ParamSpec.text("counter", false, "round", "variable with the current round").as(ParamRole.WRITES))
            .withDoc("Repeats the blocks inside until a condition on the run variables is true. A maximum number of rounds is required, so the loop always ends; reaching it fails the step unless you choose 'continue'.",
                    List.of("repeat", "until", "loop", "while", "again", "cycle", "poll", "retry", "condition"),
                    "total = 0; repeat until total >= 30 (max 10): change total by 10  ->  3 rounds",
                    List.of("log"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        int max = ctx.integer("max");
        String condition = String.valueOf(ctx.raw("condition"));
        String counter = ctx.text("counter");
        for (int round = 1; round <= max; round++) {
            ctx.checkCancelled();
            if (Conditions.test(ctx, condition, "condition")) {
                ctx.log("condition true after " + (round - 1) + " round(s)");
                return;
            }
            ctx.set(counter, round);
            ctx.runChildren();
        }
        if (Conditions.test(ctx, condition, "condition")) {
            ctx.log("condition true after " + max + " round(s)");
            return;
        }
        String message = "condition '" + condition + "' still false after the maximum of " + max + " round(s)";
        if ("fail".equals(ctx.text("onLimit"))) {
            throw new IllegalStateException(message);
        }
        ctx.log(message + ", continuing");
    }

    @Override
    public List<String> validateStep(StepDefinition step, String parentType) {
        List<String> problems = new ArrayList<>();
        Object max = step.params().get("max");
        if (max != null && !String.valueOf(max).contains("${")) {
            try {
                double m = Double.parseDouble(String.valueOf(max));
                if (m < 1 || m > HARD_LIMIT) {
                    problems.add("'max' must be between 1 and " + HARD_LIMIT + " so the loop always ends");
                }
            } catch (NumberFormatException ignored) {
                // reported by the type check
            }
        }
        return problems;
    }
}
