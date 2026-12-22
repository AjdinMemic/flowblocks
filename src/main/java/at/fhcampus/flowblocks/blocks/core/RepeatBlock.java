package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

public final class RepeatBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.container("repeat", "repeat {times} times, counter {counter}", "control",
            "Runs the nested steps several times. The counter variable holds 1..times.",
            ParamSpec.number("times", true, 3, "number of iterations"),
            ParamSpec.text("counter", false, "i", "variable that holds the current iteration").as(ParamRole.WRITES))
            .withDoc("Runs the blocks inside it several times. The counter variable tells the inner blocks which round it is (1, 2, 3, ...).",
                    List.of("repeat", "loop", "times", "again", "iterate", "counter", "every"),
                    "repeat 3 times: log round ${var:i}  ->  round 1, round 2, round 3",
                    List.of("log", "var.change"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        int times = ctx.integer("times");
        if (times < 0) {
            throw new IllegalArgumentException("times must be >= 0, got " + times);
        }
        String counter = ctx.text("counter");
        for (int i = 1; i <= times; i++) {
            ctx.checkCancelled();
            ctx.set(counter, i);
            ctx.runChildren();
        }
    }
}
