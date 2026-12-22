package at.fhcampus.flowblocks.blocks.rules;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.expr.Assignment;
import at.fhcampus.flowblocks.expr.Env;
import at.fhcampus.flowblocks.expr.Expression;
import at.fhcampus.flowblocks.expr.ExpressionException;
import at.fhcampus.flowblocks.expr.Expressions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rule engine block in the spirit of Easy Rules: every rule has a condition (when) and actions (then).
 * The rules are applied to each record of a list, in order.
 */
public final class ApplyRulesBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("rules.apply", "apply rules to {list}, {mode}", "rules",
            "Applies if-then rules to every record. 'first match' stops at the first rule that applies (like a decision table); 'all matches' applies every rule that applies.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.choice("mode", "first match", List.of("first match", "all matches"), "how many rules may apply to one record"),
            ParamSpec.rules("rules", "the rules, checked top to bottom"))
            .withDoc("Decides things with if-then rules, e.g. which dunning level an item gets. Each rule has a condition (when) and assignments (then). With 'first match', order the rules from most specific to most general.",
                    List.of("rule", "rules", "decide", "decision", "condition", "classify", "categorize", "assign", "level", "when", "then"),
                    "when daysOverdue > 30 then level = 2; fee = 5  ->  {daysOverdue: 41} becomes {daysOverdue: 41, level: 2, fee: 5}",
                    List.of("records.where", "records.group"));

    /** A parsed rule. */
    record Rule(String name, String whenSource, Expression when, List<Assignment> then) {
    }

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        List<Rule> rules = parse(ctx);
        boolean firstOnly = "first match".equals(ctx.text("mode"));
        String listVar = ctx.text("list");
        List<Map<String, Object>> records = ctx.records(listVar);
        int[] hits = new int[rules.size()];
        int untouched = 0;

        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            Map<String, Object> record = new LinkedHashMap<>(records.get(i));
            boolean matched = false;
            for (int r = 0; r < rules.size(); r++) {
                Rule rule = rules.get(r);
                try {
                    if (rule.when().test(new Env(record, ctx.today()))) {
                        Expressions.apply(rule.then(), record, ctx.today());
                        hits[r]++;
                        matched = true;
                        if (firstOnly) {
                            break;
                        }
                    }
                } catch (ExpressionException e) {
                    throw new IllegalArgumentException("rule " + (r + 1) + " '" + rule.name() + "', record " + (i + 1)
                            + ": " + e.getMessage(), e);
                }
            }
            if (!matched) {
                untouched++;
            }
            out.add(record);
        }
        ctx.set(listVar, out);
        for (int r = 0; r < rules.size(); r++) {
            ctx.log("rule '" + rules.get(r).name() + "' applied to " + hits[r] + " record(s)");
        }
        if (untouched > 0) {
            ctx.log(untouched + " record(s) matched no rule");
        }
    }

    private static List<Rule> parse(StepContext ctx) {
        Object raw = ctx.raw("rules");
        if (!(raw instanceof List<?> list)) {
            throw new IllegalArgumentException("parameter 'rules' must be a list of rules");
        }
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Map<?, ?> m = (Map<?, ?>) list.get(i);
            String name = m.get("name") == null || m.get("name").toString().isBlank() ? "#" + (i + 1) : m.get("name").toString();
            String when = ctx.resolve(String.valueOf(m.get("when")));
            String then = ctx.resolve(String.valueOf(m.get("then")));
            try {
                rules.add(new Rule(name, when, Expressions.parse(when), Expressions.parseAssignments(then)));
            } catch (ExpressionException e) {
                throw new IllegalArgumentException("rule " + (i + 1) + " '" + name + "': " + e.getMessage(), e);
            }
        }
        return rules;
    }
}
