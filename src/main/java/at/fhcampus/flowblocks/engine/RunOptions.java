package at.fhcampus.flowblocks.engine;

import java.util.Map;

/**
 * How a run is started.
 *
 * @param dryRun     compute everything, but skip blocks with side effects (files, messages, events)
 * @param variables  initial run variables (e.g. the payload of the event that triggered the run)
 * @param eventDepth number of event hops that led to this run (0 = started by a user)
 * @param startedBy  human-readable origin, e.g. "user", "event dunning.finished", "schedule 5m"
 */
public record RunOptions(boolean dryRun, Map<String, Object> variables, int eventDepth, String startedBy) {

    public static final RunOptions DEFAULT = new RunOptions(false, Map.of(), 0, "user");

    public RunOptions {
        variables = variables == null ? Map.of() : variables;
        startedBy = startedBy == null ? "user" : startedBy;
    }

    public static RunOptions dry() {
        return new RunOptions(true, Map.of(), 0, "user");
    }
}
