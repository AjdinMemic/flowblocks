package at.fhcampus.flowblocks.engine;

import com.fasterxml.jackson.annotation.JsonInclude;

/** One entry of a run's event log. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunEvent(long seq, String time, Type type, String stepPath, String stepId, String message) {

    public enum Type {
        RUN_STARTED, RUN_SUCCEEDED, RUN_FAILED, RUN_CANCELLED,
        STEP_STARTED, STEP_SUCCEEDED, STEP_RETRY, STEP_SKIPPED, STEP_FAILED, STEP_DISABLED,
        LOG, EVENT_EMITTED, COMPENSATION_STARTED, COMPENSATION_FINISHED
    }

    @Override
    public String toString() {
        return String.format("%-14s %-22s %s", type, stepPath == null ? "" : stepPath, message == null ? "" : message);
    }
}
