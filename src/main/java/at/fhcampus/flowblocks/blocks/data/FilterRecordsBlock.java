package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.blocks.Condition;
import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;
import java.util.Map;

public final class FilterRecordsBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("records.filter", "keep records in {list} where {field} {operator} {value}", "data",
            "Keeps only records matching the condition.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.text("field", true, null, "field to test"),
            ParamSpec.choice("operator", "=", Condition.OPERATORS, "comparison"),
            ParamSpec.text("value", false, "", "value to compare with"))
            .withDoc("Keeps only the records that match a condition, e.g. course = SDE. All other records are dropped.",
                    List.of("filter", "keep", "select", "where", "only", "match", "subset", "choose"),
                    "[SDE, Data, SDE] where course = SDE -> [SDE, SDE]",
                    List.of("records.dedupe", "json.write"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String listVar = ctx.text("list");
        List<Map<String, Object>> records = ctx.records(listVar);
        String field = ctx.text("field");
        String op = ctx.text("operator");
        String value = ctx.text("value");
        List<Map<String, Object>> kept = records.stream()
                .filter(r -> Condition.test(r.get(field), op, value))
                .toList();
        ctx.set(listVar, new java.util.ArrayList<>(kept));
        ctx.log("kept " + kept.size() + " of " + records.size() + " records");
    }
}
