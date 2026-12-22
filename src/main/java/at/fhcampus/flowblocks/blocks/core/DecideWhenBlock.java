package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.List;

/** One branch of a decide block. The decide block evaluates the condition; this block only runs its steps. */
public final class DecideWhenBlock implements Block {

    public static final String TYPE = "decide.when";

    private static final BlockSpec SPEC = BlockSpec.container(TYPE, "when {condition}", "control",
            "A branch of 'decide'. Runs its blocks if the condition is the first true one.",
            ParamSpec.expression("condition", true, null, "condition on run variables, e.g. dunnings > 10"))
            .withDoc("A branch inside 'decide'. Its condition is written on run variables (lists count as their number of items), e.g. dunnings == 0 or total >= 1000.",
                    List.of("when", "branch", "case", "condition", "path"),
                    "when dunnings > reviewLimit -> runs only if more dunnings than the review limit",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        ctx.runChildren();
    }

    @Override
    public List<String> validateStep(StepDefinition step, String parentType) {
        return DecideBlock.TYPE.equals(parentType) ? List.of() : List.of("'when' can only be placed directly inside a 'decide' block");
    }
}
