package at.fhcampus.flowblocks.definition;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * A complete workflow: ordered steps + default error policy.
 * Created in code, loaded from JSON or built in the block editor.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record WorkflowDefinition(String id, String name, String description,
                                 ErrorPolicy defaultOnError, List<StepDefinition> steps, List<Trigger> triggers) {

    /**
     * Starts the workflow without a user: {@code on} = when an event with this name is emitted
     * (choreography, '*' at the end matches a prefix), {@code every} = on a schedule, e.g. "30s", "5m", "1h".
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Trigger(String on, String every) {
    }

    public WorkflowDefinition {
        steps = steps == null ? List.of() : List.copyOf(steps);
        triggers = triggers == null ? List.of() : List.copyOf(triggers);
    }

    public WorkflowDefinition(String id, String name, String description, ErrorPolicy defaultOnError,
                              List<StepDefinition> steps) {
        this(id, name, description, defaultOnError, steps, null);
    }

    public static WorkflowDefinition of(String id, List<StepDefinition> steps) {
        return new WorkflowDefinition(id, id, null, null, steps);
    }

    public ErrorPolicy defaultPolicy() {
        return defaultOnError == null ? ErrorPolicy.STOP : defaultOnError;
    }

    public WorkflowDefinition withId(String newId) {
        return new WorkflowDefinition(newId, name, description, defaultOnError, steps, triggers);
    }
}
