package at.fhcampus.flowblocks.core;

import java.util.Map;

/**
 * An event in the choreography: emitted by a workflow (block "emit") or from outside (POST /events/{name}).
 * Workflows with a matching trigger start and receive the payload as run variables.
 *
 * @param depth how many event hops led here; the engine stops chains that get too deep (cycles)
 */
public record FlowEvent(String name, Map<String, Object> payload, String sourceWorkflow, String sourceRun,
                        int depth, String time) {
}
