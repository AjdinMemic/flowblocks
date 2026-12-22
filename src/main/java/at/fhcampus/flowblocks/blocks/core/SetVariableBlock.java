package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

public final class SetVariableBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("var.set", "set {name} to {value}", "variables",
            "Stores a value. Numbers are stored as numbers, everything else as text.",
            ParamSpec.text("name", true, null, "variable name").as(ParamRole.WRITES),
            ParamSpec.text("value", false, "", "value, may use ${var:other}"))
            .withDoc("Stores a value under a name so later blocks can use it with ${var:name}. Numbers are stored as numbers.",
                    List.of("variable", "set", "store", "remember", "value", "define"),
                    "set total to 0 -> total = 0",
                    List.of("var.change", "log"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String value = ctx.text("value");
        Object stored = value;
        try {
            stored = Double.parseDouble(value.trim());
        } catch (NumberFormatException | NullPointerException ignored) {
            // keep text
        }
        ctx.set(ctx.text("name"), stored);
    }
}
