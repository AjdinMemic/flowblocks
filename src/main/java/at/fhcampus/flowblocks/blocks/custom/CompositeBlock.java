package at.fhcampus.flowblocks.blocks.custom;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockDoc;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.CustomBlockDefinition;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Runs the inner steps of a {@link CustomBlockDefinition} with the block's parameters filled in. */
public final class CompositeBlock implements Block {

    public static final String CATEGORY = "my blocks";
    static final Pattern PARAM = Pattern.compile("\\$\\{param:([A-Za-z0-9_]+)}");

    private final CustomBlockDefinition definition;
    private final BlockSpec spec;

    public CompositeBlock(CustomBlockDefinition def) {
        this.definition = def;
        List<ParamSpec> params = def.params().stream()
                .map(p -> ParamSpec.text(p.name(), p.defaultValue() == null, p.defaultValue(), p.help()))
                .toList();
        List<String> tags = new ArrayList<>(Arrays.asList(def.label().replaceAll("\\{\\w+}", " ").toLowerCase().split("\\W+")));
        tags.removeIf(String::isBlank);
        String summary = (def.description() == null || def.description().isBlank()
                ? "Your own block." : def.description())
                + " Contains " + def.steps().size() + " block(s): "
                + String.join(", ", def.steps().stream().map(StepDefinition::type).toList()) + ".";
        this.spec = new BlockSpec(def.type(), def.label(), CATEGORY, summary, params, false,
                new BlockDoc(summary, tags, null, List.of()));
    }

    public CustomBlockDefinition definition() {
        return definition;
    }

    @Override
    public BlockSpec spec() {
        return spec;
    }

    @Override
    public void execute(StepContext ctx) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (CustomBlockDefinition.Param p : definition.params()) {
            values.put(p.name(), ctx.text(p.name()));
        }
        ctx.runSteps(substitute(definition.steps(), values));
    }

    @Override
    public List<StepDefinition> expand(Map<String, Object> params) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (CustomBlockDefinition.Param p : definition.params()) {
            Object v = params.get(p.name());
            values.put(p.name(), v == null || v.toString().isBlank() ? p.defaultValue() : v);
        }
        return substitute(definition.steps(), values);
    }

    /** Copies the steps, replacing ${param:x} in every text value (also inside rule lists). */
    static List<StepDefinition> substitute(List<StepDefinition> steps, Map<String, Object> values) {
        List<StepDefinition> out = new ArrayList<>();
        for (StepDefinition s : steps) {
            Map<String, Object> params = new LinkedHashMap<>();
            s.params().forEach((k, v) -> params.put(k, replace(v, values)));
            out.add(new StepDefinition(s.id(), s.type(), params, s.enabled(), s.onError(),
                    substitute(s.children(), values), s.timeoutMs(), substitute(s.compensate(), values)));
        }
        return out;
    }

    private static Object replace(Object v, Map<String, Object> values) {
        if (v instanceof String s) {
            Matcher m = PARAM.matcher(s);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                Object val = values.get(m.group(1));
                m.appendReplacement(sb, Matcher.quoteReplacement(val == null ? "" : val.toString()));
            }
            m.appendTail(sb);
            return sb.toString();
        }
        if (v instanceof List<?> list) {
            return list.stream().map(x -> replace(x, values)).toList();
        }
        if (v instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((k, x) -> copy.put(String.valueOf(k), replace(x, values)));
            return copy;
        }
        return v;
    }

    /** All ${param:x} names used anywhere in the steps. */
    static java.util.Set<String> usedParams(List<StepDefinition> steps) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (StepDefinition s : steps) {
            s.params().values().forEach(v -> collect(v, out));
            out.addAll(usedParams(s.children()));
        }
        return out;
    }

    private static void collect(Object v, java.util.Set<String> out) {
        if (v instanceof String s) {
            Matcher m = PARAM.matcher(s);
            while (m.find()) out.add(m.group(1));
        } else if (v instanceof List<?> l) {
            l.forEach(x -> collect(x, out));
        } else if (v instanceof Map<?, ?> m) {
            m.values().forEach(x -> collect(x, out));
        }
    }
}
