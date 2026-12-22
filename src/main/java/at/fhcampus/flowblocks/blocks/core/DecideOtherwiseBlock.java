package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.List;

/** Fallback branch of a decide block: runs when no 'when' branch matched. */
public final class DecideOtherwiseBlock implements Block {

    public static final String TYPE = "decide.otherwise";

    private static final BlockSpec SPEC = BlockSpec.container(TYPE, "otherwise", "control",
            "The last branch of 'decide'. Runs when no 'when' branch matched.")
            .withDoc("The fallback branch inside 'decide': runs when none of the 'when' conditions is true. Must be the last branch.",
                    List.of("otherwise", "else", "default", "fallback", "branch"),
                    "decide: when x > 10 -> A | otherwise -> B (B runs for x = 3)",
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
        return DecideBlock.TYPE.equals(parentType) ? List.of() : List.of("'otherwise' can only be placed directly inside a 'decide' block");
    }
}
