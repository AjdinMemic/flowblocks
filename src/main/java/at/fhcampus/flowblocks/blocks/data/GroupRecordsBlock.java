package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GroupRecordsBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("records.group", "group {list} by {by} into {into}", "data",
            "One record per key with count, sums, maximums and the original records in 'items'.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.READS),
            ParamSpec.list("by", true, null, "key field(s)"),
            ParamSpec.text("into", false, "groups", "variable for the groups").as(ParamRole.WRITES),
            ParamSpec.list("sum", false, "", "fields to add up -> <field>_sum"),
            ParamSpec.list("max", false, "", "fields to take the maximum of -> <field>_max"),
            ParamSpec.list("carry", false, "", "fields copied from the first record, e.g. name"))
            .withDoc("Combines records with the same key into one, e.g. all open items of one customer. Each group gets count, <field>_sum, <field>_max and the original records in 'items'.",
                    List.of("group", "aggregate", "combine", "sum", "total", "per", "customer", "partner", "bundle", "max"),
                    "3 items of partner 1001 (12.50 + 80 + 7.50)  ->  {partner: 1001, count: 3, amount_sum: 100.00, items: [...]}",
                    List.of("rules.apply", "json.write"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        List<String> by = ctx.list("by");
        List<String> sum = ctx.list("sum");
        List<String> max = ctx.list("max");
        List<String> carry = ctx.list("carry");
        Map<List<Object>, Map<String, Object>> groups = new LinkedHashMap<>();
        List<Map<String, Object>> records = ctx.records(ctx.text("list"));

        for (int i = 0; i < records.size(); i++) {
            Map<String, Object> r = records.get(i);
            List<Object> key = by.stream().map(f -> (Object) String.valueOf(r.get(f))).toList();
            Map<String, Object> g = groups.computeIfAbsent(key, k -> {
                Map<String, Object> n = new LinkedHashMap<>();
                by.forEach(f -> n.put(f, r.get(f)));
                carry.forEach(f -> n.put(f, r.get(f)));
                n.put("count", 0);
                sum.forEach(f -> n.put(f + "_sum", BigDecimal.ZERO));
                n.put("items", new ArrayList<Map<String, Object>>());
                return n;
            });
            g.put("count", (int) g.get("count") + 1);
            for (String f : sum) {
                g.put(f + "_sum", ((BigDecimal) g.get(f + "_sum")).add(number(r.get(f), f, i)));
            }
            for (String f : max) {
                BigDecimal v = number(r.get(f), f, i);
                Object cur = g.get(f + "_max");
                if (cur == null || v.compareTo((BigDecimal) cur) > 0) {
                    g.put(f + "_max", v);
                }
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> items = (List<Map<String, Object>>) g.get("items");
            items.add(r);
        }
        ctx.set(ctx.text("into"), new ArrayList<>(groups.values()));
        ctx.log(records.size() + " record(s) grouped into " + groups.size() + " group(s) by " + String.join(", ", by));
    }

    private static BigDecimal number(Object v, String field, int index) {
        try {
            return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("record " + (index + 1) + ": field '" + field + "' is not a number: '" + v + "'");
        }
    }
}
