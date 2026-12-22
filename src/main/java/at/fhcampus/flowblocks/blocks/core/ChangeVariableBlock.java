package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

public final class ChangeVariableBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("var.change", "change {name} by {by}", "variables",
            "Adds a number to a variable (missing variables start at 0).",
            ParamSpec.text("name", true, null, "variable name").as(ParamRole.UPDATES),
            ParamSpec.number("by", true, 1, "amount to add"))
            .withDoc("Adds a number to a variable, e.g. to count things inside a loop. Use a negative number to subtract.",
                    List.of("variable", "count", "counter", "add", "increase", "sum", "total", "plus"),
                    "total = 10, change total by 5 -> total = 15",
                    List.of("log"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String name = ctx.text("name");
        Object current = ctx.get(name);
        double base;
        if (current == null) {
            base = 0;
        } else if (current instanceof Number n) {
            base = n.doubleValue();
        } else {
            try {
                base = Double.parseDouble(current.toString());
            } catch (NumberFormatException e) {
                throw new IllegalStateException("variable '" + name + "' is not a number: '" + current + "'");
            }
        }
        ctx.set(name, base + ctx.number("by"));
    }
}
