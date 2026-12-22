package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

public final class WaitBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("wait", "wait {ms} ms", "control",
            "Pauses the run. Can be cancelled.",
            ParamSpec.number("ms", true, 1000, "milliseconds"))
            .withDoc("Pauses the workflow for a number of milliseconds (1000 ms = 1 second). Useful between calls to a slow service. A paused run can still be stopped.",
                    List.of("wait", "pause", "delay", "sleep", "slow"),
                    "wait 500 ms -> continues half a second later",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) throws InterruptedException {
        ctx.sleep((long) ctx.number("ms"));
    }
}
