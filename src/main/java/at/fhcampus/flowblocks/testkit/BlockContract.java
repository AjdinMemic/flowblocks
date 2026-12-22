package at.fhcampus.flowblocks.testkit;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.ParamType;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The contract every block must meet, as a reusable check (Design by Contract for the extension point).
 * Use it in your own tests:
 *
 * <pre>
 * &#64;Test void myBlockMeetsTheContract() {
 *     BlockContract.assertValid(new MyBlock());
 * }
 * </pre>
 */
public final class BlockContract {

    private static final Pattern TYPE = Pattern.compile("[a-z][a-z0-9]*([.-][a-z0-9]+)*");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");

    private BlockContract() {
    }

    /** Returns one message per violated rule (empty = the block meets the contract). */
    public static List<String> check(Block block) {
        List<String> problems = new ArrayList<>();
        BlockSpec spec;
        try {
            spec = block.spec();
        } catch (RuntimeException e) {
            return List.of("spec() throws: " + e);
        }
        if (spec == null) return List.of("spec() returns null");
        String t = spec.type();
        if (t == null || !TYPE.matcher(t).matches()) {
            problems.add("type '" + t + "' must be lowercase words separated by '.' or '-', e.g. records.count");
        }
        if (spec.label() == null || spec.label().isBlank()) problems.add("label is empty");
        if (spec.category() == null || spec.category().isBlank()) problems.add("category is empty");

        Set<String> names = new HashSet<>();
        for (ParamSpec p : spec.params()) {
            if (!names.add(p.name())) problems.add("parameter '" + p.name() + "' is declared twice");
            if (p.type() == ParamType.CHOICE && p.choices().isEmpty()) problems.add("choice parameter '" + p.name() + "' has no choices");
            if (p.type() == ParamType.CHOICE && p.defaultValue() != null && !p.choices().contains(String.valueOf(p.defaultValue()))) {
                problems.add("default of '" + p.name() + "' is not one of its choices");
            }
            if (p.type() == ParamType.NUMBER && p.defaultValue() != null && !isNumber(p.defaultValue())) {
                problems.add("default of number parameter '" + p.name() + "' is not a number");
            }
            if (p.role() != ParamRole.VALUE && p.type() != ParamType.TEXT) {
                problems.add("parameter '" + p.name() + "' names a variable, so it must be TEXT");
            }
        }
        if (spec.label() != null) {
            Matcher m = PLACEHOLDER.matcher(spec.label());
            while (m.find()) {
                if (!names.contains(m.group(1))) problems.add("label uses {" + m.group(1) + "} but there is no such parameter");
            }
        }
        if (spec.doc() == null) {
            problems.add("no documentation: add withDoc(...) or the summary/tags of @FlowBlock, so the assistant can explain and find the block");
        } else {
            if (spec.doc().summary() == null || spec.doc().summary().isBlank()) problems.add("doc summary is empty");
            if (spec.doc().tags().isEmpty()) problems.add("doc has no tags, so the assistant cannot find the block");
        }
        return problems;
    }

    /** Throws an AssertionError listing all violations. */
    public static void assertValid(Block block) {
        List<String> problems = check(block);
        if (!problems.isEmpty()) {
            throw new AssertionError("block '" + safeType(block) + "' violates the block contract:\n  - "
                    + String.join("\n  - ", problems));
        }
    }

    private static String safeType(Block b) {
        try {
            return b.type();
        } catch (RuntimeException e) {
            return b.getClass().getName();
        }
    }

    private static boolean isNumber(Object v) {
        if (v instanceof Number) return true;
        try {
            new BigDecimal(String.valueOf(v).trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
