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
import java.util.List;
import java.util.Map;

public final class WhereBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("records.where", "split {list}: keep where {condition}, others into {restInto}", "rules",
            "Splits a list with a condition: matching records stay, the others go to a second variable.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.expression("condition", true, null, "e.g. level > 0 and block != 'X'"),
            ParamSpec.text("restInto", false, "rest", "variable for records that do not match").as(ParamRole.WRITES))
            .withDoc("Keeps the records that match a condition and moves all others into a separate list, so nothing gets lost silently.",
                    List.of("where", "filter", "keep", "split", "select", "condition", "exclude", "separate"),
                    "level > 0  ->  records: [level 1, level 3], rest: [level 0]",
                    List.of("records.group", "json.write"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        Expression condition = Expressions.parse(ctx.resolve(String.valueOf(ctx.raw("condition"))));
        String listVar = ctx.text("list");
        List<Map<String, Object>> keep = new ArrayList<>();
        List<Map<String, Object>> rest = new ArrayList<>();
        List<Map<String, Object>> records = ctx.records(listVar);
        for (int i = 0; i < records.size(); i++) {
            Map<String, Object> r = records.get(i);
            try {
                (condition.test(new Env(r, ctx.today())) ? keep : rest).add(r);
            } catch (ExpressionException e) {
                throw new IllegalArgumentException("record " + (i + 1) + ": " + e.getMessage(), e);
            }
        }
        ctx.set(listVar, keep);
        ctx.set(ctx.text("restInto"), rest);
        ctx.log(keep.size() + " kept, " + rest.size() + " moved to '" + ctx.text("restInto") + "'");
    }
}
