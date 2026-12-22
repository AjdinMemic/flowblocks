package at.fhcampus.flowblocks.core;

/**
 * Observer of run events (observability plane). Observers only watch: an exception in an observer is ignored
 * and never changes the run. Examples: audit log file, metrics, notifications.
 */
@FunctionalInterface
public interface RunObserver {

    /**
     * @param workflowId workflow of the run
     * @param runId      the run
     * @param event      what happened (RUN_STARTED, STEP_FAILED, ...)
     */
    void onEvent(String workflowId, String runId, at.fhcampus.flowblocks.engine.RunEvent event);
}
