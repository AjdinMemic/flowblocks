package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.blocks.Condition;
import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

public final class IfBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.container("if", "if {variable} {operator} {value} then", "control",
            "Runs the nested steps only if the condition holds. Lists are compared by their size.",
            ParamSpec.text("variable", true, null, "variable to test").as(ParamRole.READS),
            ParamSpec.choice("operator", ">", Condition.OPERATORS, "comparison"),
            ParamSpec.text("value", false, "0", "value to compare with"))
            .withDoc("Runs the blocks inside it only when a condition is true, e.g. only write the rejected records if there are any. Lists are compared by their number of items.",
                    List.of("if", "condition", "when", "only", "check", "decide", "branch", "compare"),
                    "if rejected > 0 -> write rejected.json (skipped when the list is empty)",
                    List.of("log", "json.write"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String variable = ctx.text("variable");
        Object current = ctx.get(variable);
        boolean result = Condition.test(current, ctx.text("operator"), ctx.text("value"));
        ctx.log("condition " + variable + " " + ctx.text("operator") + " " + ctx.text("value") + " -> " + result);
        if (result) {
            ctx.runChildren();
        }
    }
}
