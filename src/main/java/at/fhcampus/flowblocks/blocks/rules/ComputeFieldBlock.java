package at.fhcampus.flowblocks.blocks.rules;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.expr.Env;
import at.fhcampus.flowblocks.expr.Expression;
import at.fhcampus.flowblocks.expr.ExpressionException;
import at.fhcampus.flowblocks.expr.Expressions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ComputeFieldBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("records.compute", "compute {field} = {expression} in {list}", "rules",
            "Calculates a field for every record with an expression.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.text("field", true, null, "field to set (new or existing)"),
            ParamSpec.expression("expression", true, null, "e.g. amount * 1.2 or daysSince(dueDate)"))
            .withDoc("Calculates a new field for every record, e.g. days overdue from a due date, or a total from amount and fee.",
                    List.of("compute", "calculate", "formula", "derive", "field", "days", "date", "overdue", "math", "total"),
                    "set daysOverdue = daysBetween(dueDate, '2026-12-20')  ->  {dueDate: 2026-11-01} gets daysOverdue: 49",
                    List.of("rules.apply", "records.where"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String field = ctx.text("field");
        String source = ctx.resolve(String.valueOf(ctx.raw("expression")));
        Expression expression = Expressions.parse(source);
        String listVar = ctx.text("list");
        List<Map<String, Object>> out = new ArrayList<>();
        List<Map<String, Object>> records = ctx.records(listVar);
        for (int i = 0; i < records.size(); i++) {
            Map<String, Object> record = new LinkedHashMap<>(records.get(i));
            try {
                record.put(field, expression.eval(new Env(record, ctx.today())));
            } catch (ExpressionException e) {
                throw new IllegalArgumentException("record " + (i + 1) + ": " + e.getMessage(), e);
            }
            out.add(record);
        }
        ctx.set(listVar, out);
        ctx.log("set '" + field + "' for " + out.size() + " record(s)");
    }
}
