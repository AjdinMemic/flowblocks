package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

public final class NormalizeFieldBlock implements Block {

    private static final Map<String, UnaryOperator<String>> OPS = Map.of(
            "trim", String::trim,
            "lowercase", s -> s.toLowerCase(Locale.ROOT),
            "uppercase", s -> s.toUpperCase(Locale.ROOT),
            "collapse-spaces", s -> s.replaceAll("\\s+", " "),
            "capitalize", NormalizeFieldBlock::capitalize);

    private static final BlockSpec SPEC = BlockSpec.of("records.normalize", "normalize {field} in {list} with {ops}", "data",
            "Transforms one field of every record. ops: trim, lowercase, uppercase, collapse-spaces, capitalize (combine with + or ,).",
            ParamSpec.text("field", true, "email", "field to transform"),
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.list("ops", true, "trim + lowercase", "operations, applied left to right"))
            .withDoc("Cleans up one field in every record: remove surrounding spaces, change upper/lower case. Do this before comparing or removing duplicates.",
                    List.of("normalize", "clean", "cleanup", "trim", "lowercase", "uppercase", "case", "spaces", "format", "tidy", "capitalize", "standardize", "email"),
                    "\"  Anna@X.at \" with trim + lowercase -> \"anna@x.at\"",
                    List.of("records.validate", "records.dedupe"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        List<String> ops = ctx.list("ops");
        for (String op : ops) {
            if (!OPS.containsKey(op)) {
                throw new IllegalArgumentException("unknown operation '" + op + "', allowed: " + OPS.keySet());
            }
        }
        String field = ctx.text("field");
        String listVar = ctx.text("list");
        List<Map<String, Object>> out = new ArrayList<>();
        int changed = 0;
        for (Map<String, Object> r : ctx.records(listVar)) {
            Map<String, Object> copy = new LinkedHashMap<>(r);
            Object v = copy.get(field);
            if (v != null) {
                String s = v.toString();
                for (String op : ops) {
                    s = OPS.get(op).apply(s);
                }
                if (!s.equals(v)) {
                    changed++;
                }
                copy.put(field, s);
            }
            out.add(copy);
        }
        ctx.set(listVar, out);
        ctx.log("normalized '" + field + "' (" + String.join("+", ops) + "), " + changed + " value(s) changed");
    }

    private static String capitalize(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.split(" ", -1)) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }
}
