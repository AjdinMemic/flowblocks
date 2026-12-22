package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

public final class LogBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("log", "log {message}", "variables",
            "Writes a message to the run log. Use ${var:name} to print variables.",
            ParamSpec.text("message", true, null, "text to log"))
            .withDoc("Writes a message to the run log, the list on the Run tab. Insert variables with ${var:name}; for a list you get its number of items.",
                    List.of("log", "print", "show", "message", "say", "debug", "output"),
                    "log Found ${var:records} records -> Found 4 records",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        ctx.log(ctx.text("message"));
    }
}
