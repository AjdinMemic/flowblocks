package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.AdviceRule;
import at.fhcampus.flowblocks.core.Hint;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Domain knowledge about the data blocks, used by the assistant. */
final class DataAdviceRules {

    private DataAdviceRules() {
    }

    static List<AdviceRule> all() {
        return List.of(DataAdviceRules::normalizeBeforeDedupe, DataAdviceRules::nothingSaved,
                DataAdviceRules::emailOnlyRequired);
    }

    /** Duplicates are compared exactly: "Anna@X.at " and "anna@x.at" differ unless normalized first. */
    private static List<Hint> normalizeBeforeDedupe(at.fhcampus.flowblocks.definition.WorkflowDefinition def,
                                                    at.fhcampus.flowblocks.core.BlockRegistry registry) {
        List<Hint> hints = new ArrayList<>();
        Set<String> normalized = new HashSet<>();
        for (StepDefinition s : flatten(def.steps())) {
            if (s.type().equals("records.normalize")) {
                normalized.add(param(s, "field", "email"));
            } else if (s.type().equals("records.dedupe")) {
                for (String key : list(param(s, "by", "email"))) {
                    if (!normalized.contains(key)) {
                        hints.add(Hint.warning(s.id(), "Duplicates are compared exactly, so 'Anna@X.at ' and 'anna@x.at' "
                                + "count as different. Normalize '" + key + "' above this block.", "records.normalize"));
                    }
                }
            }
        }
        return hints;
    }

    /** Data is loaded and processed but never written anywhere. */
    private static List<Hint> nothingSaved(at.fhcampus.flowblocks.definition.WorkflowDefinition def,
                                           at.fhcampus.flowblocks.core.BlockRegistry registry) {
        List<StepDefinition> all = flatten(def.steps());
        boolean reads = all.stream().anyMatch(s -> s.type().equals("csv.read"));
        boolean writes = all.stream().anyMatch(s -> s.type().equals("json.write"));
        if (reads && !writes) {
            return List.of(Hint.info(null, "The records are processed but not saved. Add 'write to JSON' at the end.", "json.write"));
        }
        return List.of();
    }

    /** "required: email" only checks that the field is filled, not that it is an address. */
    private static List<Hint> emailOnlyRequired(at.fhcampus.flowblocks.definition.WorkflowDefinition def,
                                                at.fhcampus.flowblocks.core.BlockRegistry registry) {
        List<Hint> hints = new ArrayList<>();
        for (StepDefinition s : flatten(def.steps())) {
            if (!s.type().equals("records.validate")) {
                continue;
            }
            List<String> required = list(param(s, "required", "name, email"));
            List<String> emailFields = list(param(s, "emailFields", ""));
            for (String field : required) {
                if (field.toLowerCase(Locale.ROOT).contains("mail") && !emailFields.contains(field)) {
                    hints.add(Hint.info(s.id(), "'" + field + "' is only checked for being filled. Add it to the "
                            + "e-mail fields to also check that it looks like an address.", null));
                }
            }
        }
        return hints;
    }

    // ---------------------------------------------------------------- helpers

    private static List<StepDefinition> flatten(List<StepDefinition> steps) {
        List<StepDefinition> out = new ArrayList<>();
        for (StepDefinition s : steps) {
            if (s.active()) {
                out.add(s);
                out.addAll(flatten(s.children()));
            }
        }
        return out;
    }

    private static String param(StepDefinition s, String name, String def) {
        Object v = s.params().get(name);
        return v == null || v.toString().isBlank() ? def : v.toString();
    }

    private static List<String> list(String s) {
        return Arrays.stream(s.split("[,+]")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }
}
