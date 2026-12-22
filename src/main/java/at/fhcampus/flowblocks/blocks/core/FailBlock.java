package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

/** Deliberately fails - handy to try out error policies (stop / skip / retry). */
public final class FailBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("fail", "fail with {message} on first {attempts} attempts", "debug",
            "Throws an error. attempts = 0 means: always fail; 2 means: fail twice, then succeed (to test retry).",
            ParamSpec.text("message", false, "simulated error", "error message"),
            ParamSpec.number("attempts", false, 0, "how many attempts fail (0 = all)"))
            .withDoc("Fails on purpose so you can try out error handling: STOP, SKIP or RETRY in the block options. With attempts = 2 it fails twice and then works, which simulates a temporary problem.",
                    List.of("fail", "error", "test", "simulate", "crash", "exception", "retry"),
                    "fail on first 2 attempts + RETRY 3 times -> succeeds on attempt 3",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        int attempts = ctx.integer("attempts");
        if (attempts == 0 || ctx.attempt() <= attempts) {
            throw new IllegalStateException(ctx.text("message"));
        }
        ctx.log("succeeded on attempt " + ctx.attempt());
    }
}
