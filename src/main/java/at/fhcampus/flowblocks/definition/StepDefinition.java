package at.fhcampus.flowblocks.definition;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One step of a workflow: which block, with which parameters.
 *
 * @param id       unique within the workflow, used in events and errors
 * @param type     block type, e.g. "csv.read"
 * @param enabled  disabled steps are skipped (default true)
 * @param onError  overrides the workflow's default error policy
 * @param children   nested steps, only for container blocks (repeat, if, decide)
 * @param timeoutMs  execution policy: the step fails if it runs longer (then onError applies)
 * @param compensate saga: steps that undo this step's effect if a LATER step makes the run fail
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record StepDefinition(String id, String type, Map<String, Object> params, Boolean enabled,
                             ErrorPolicy onError, List<StepDefinition> children, Long timeoutMs,
                             List<StepDefinition> compensate) {

    public StepDefinition {
        params = params == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(params));
        children = children == null ? List.of() : List.copyOf(children);
        compensate = compensate == null ? List.of() : List.copyOf(compensate);
    }

    public StepDefinition(String id, String type, Map<String, Object> params, Boolean enabled,
                          ErrorPolicy onError, List<StepDefinition> children) {
        this(id, type, params, enabled, onError, children, null, null);
    }

    public static StepDefinition of(String id, String type, Map<String, Object> params) {
        return new StepDefinition(id, type, params, null, null, null);
    }

    public boolean active() {
        return enabled == null || enabled;
    }

    public StepDefinition withOnError(ErrorPolicy policy) {
        return new StepDefinition(id, type, params, enabled, policy, children, timeoutMs, compensate);
    }

    public StepDefinition withEnabled(boolean value) {
        return new StepDefinition(id, type, params, value, onError, children, timeoutMs, compensate);
    }

    public StepDefinition withChildren(List<StepDefinition> nested) {
        return new StepDefinition(id, type, params, enabled, onError, nested, timeoutMs, compensate);
    }

    public StepDefinition withTimeout(long ms) {
        return new StepDefinition(id, type, params, enabled, onError, children, ms, compensate);
    }

    public StepDefinition withCompensate(List<StepDefinition> undo) {
        return new StepDefinition(id, type, params, enabled, onError, children, timeoutMs, undo);
    }
}
