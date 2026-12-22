package at.fhcampus.flowblocks.assist;

import at.fhcampus.flowblocks.core.AdviceRule;
import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.Hint;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Looks at a workflow definition (without running it) and gives advice:
 * data-flow problems, unused results, empty containers, plus the rules contributed by block packs.
 * Also suggests which blocks usually come next.
 */
public final class WorkflowAdvisor {

    /** Result of a check: hints plus suggested next blocks. */
    public record Advice(List<Hint> hints, List<String> next) {
    }

    private static final Pattern VAR_PLACEHOLDER = Pattern.compile("\\$\\{var:([^}]+)}");

    private final BlockRegistry registry;

    public WorkflowAdvisor(BlockRegistry registry) {
        this.registry = registry;
    }

    public Advice advise(WorkflowDefinition definition) {
        List<Hint> hints = new ArrayList<>();
        Flow flow = new Flow();
        Set<String> defined = new HashSet<>();
        List<String> events = definition.triggers().stream()
                .map(at.fhcampus.flowblocks.definition.WorkflowDefinition.Trigger::on)
                .filter(java.util.Objects::nonNull).toList();
        if (!events.isEmpty()) {          // started by an event: these come with it
            defined.add("event");
            defined.add("eventSource");
            flow.events = String.join(", ", events);
        }
        walk(definition.steps(), defined, flow, hints);

        // results that are produced but never used
        flow.written.forEach((variable, stepId) -> {
            if (!flow.read.contains(variable)) {
                hints.add(Hint.info(stepId, "The result '" + variable + "' is created here but no later block uses it.", null));
            }
        });

        for (AdviceRule rule : registry.adviceRules()) {
            hints.addAll(rule.check(definition, registry));
        }
        return new Advice(hints, next(definition));
    }

    // ---------------------------------------------------------------- data flow

    private static final class Flow {
        final Map<String, String> written = new LinkedHashMap<>(); // variable -> step id (WRITES only)
        final Set<String> read = new HashSet<>();
        String events; // non-null when the workflow is started by events: missing variables may be in the payload
    }

    private void walk(List<StepDefinition> steps, Set<String> defined, Flow flow, List<Hint> hints) {
        for (StepDefinition step : steps) {
            if (!step.active()) {
                hints.add(Hint.info(step.id(), "This step is disabled and will be skipped.", null));
                continue;
            }
            Optional<Block> block = registry.find(step.type());
            if (block.isEmpty()) {
                continue; // the validator reports unknown types
            }
            BlockSpec spec = block.get().spec();

            for (ParamSpec p : spec.params()) {
                String value = value(step, p);
                if (value == null || value.isBlank()) {
                    continue;
                }
                if (p.role() == ParamRole.READS || p.role() == ParamRole.UPDATES) {
                    flow.read.add(value);
                    if (!defined.contains(value)) {
                        hints.add(missing(flow, step.id(), "Uses '" + value + "', but no block above creates it.", value,
                                producerOf(value).orElse(null)));
                        defined.add(value); // report once
                    }
                }
                Matcher m = VAR_PLACEHOLDER.matcher(value);
                while (m.find()) {
                    String used = m.group(1);
                    flow.read.add(used);
                    if (!defined.contains(used)) {
                        hints.add(missing(flow, step.id(), "The text uses ${var:" + used + "}, but '" + used
                                + "' is not set by any block above.", used, "var.set"));
                        defined.add(used);
                    }
                }
            }

            Set<String> writes = new LinkedHashSet<>();
            for (ParamSpec p : spec.params()) {
                String value = value(step, p);
                if (value != null && !value.isBlank() && (p.role() == ParamRole.WRITES || p.role() == ParamRole.UPDATES)) {
                    writes.add(value);
                    if (p.role() == ParamRole.WRITES && !spec.container()) {
                        flow.written.putIfAbsent(value, step.id());
                    }
                }
            }

            List<StepDefinition> inside = block.get().expand(step.params());
            if (!inside.isEmpty()) {           // My Block: follow the data flow through its inner steps
                Flow innerFlow = new Flow();
                walk(inside, defined, innerFlow, new ArrayList<>());
                flow.read.addAll(innerFlow.read);
                innerFlow.written.keySet().forEach(v -> flow.written.putIfAbsent(v, step.id()));
            }
            for (Object v : step.params().values()) {
                if (String.valueOf(v).contains("${param:")) {
                    hints.add(Hint.info(step.id(), "${param:...} is only filled in when this workflow is saved as a block.", null));
                    break;
                }
            }

            if (spec.container()) {
                if (step.children().isEmpty()) {
                    hints.add(Hint.warning(step.id(), "This block has no blocks inside, so it does nothing.", null));
                }
                Set<String> inner = new HashSet<>(defined);
                inner.addAll(writes); // e.g. the repeat counter is visible inside the loop
                walk(step.children(), inner, flow, hints);
                defined.addAll(inner);
            } else {
                defined.addAll(writes);
            }
        }
    }

    /** In event-triggered workflows a "missing" variable is normally part of the event payload: only a note. */
    private static Hint missing(Flow flow, String stepId, String warning, String variable, String fix) {
        if (flow.events != null) {
            return Hint.info(stepId, "'" + variable + "' is not created by a block above, so it must come with the payload of '"
                    + flow.events + "' (block 'emit ... with " + variable + "' in the sending workflow).", null);
        }
        return Hint.warning(stepId, warning, fix);
    }

    private static String value(StepDefinition step, ParamSpec p) {
        Object v = step.params().get(p.name());
        if (v == null || v.toString().isBlank()) {
            v = p.defaultValue();
        }
        return v == null ? null : v.toString().trim();
    }

    /** First block whose default output variable has this name (e.g. "records" -> csv.read). */
    private Optional<String> producerOf(String variable) {
        for (BlockSpec spec : registry.specs()) {
            for (ParamSpec p : spec.params()) {
                if (p.role() == ParamRole.WRITES && variable.equals(String.valueOf(p.defaultValue())) && !spec.container()) {
                    return Optional.of(spec.type());
                }
            }
        }
        return Optional.empty();
    }

    // ---------------------------------------------------------------- next step

    private List<String> next(WorkflowDefinition definition) {
        List<StepDefinition> active = definition.steps().stream().filter(StepDefinition::active).toList();
        if (active.isEmpty()) {
            return startBlocks();
        }
        StepDefinition last = active.get(active.size() - 1);
        return registry.find(last.type())
                .map(b -> b.spec().doc() == null ? List.<String>of() : b.spec().doc().next())
                .orElse(List.of());
    }

    /** Blocks that only produce data: good first blocks for an empty workflow. */
    private List<String> startBlocks() {
        List<String> out = new ArrayList<>();
        for (BlockSpec spec : registry.specs()) {
            boolean writes = spec.params().stream().anyMatch(p -> p.role() == ParamRole.WRITES);
            boolean reads = spec.params().stream().anyMatch(p -> p.role() == ParamRole.READS || p.role() == ParamRole.UPDATES);
            if (writes && !reads && !spec.container()) {
                out.add(spec.type());
            }
        }
        return out;
    }
}
