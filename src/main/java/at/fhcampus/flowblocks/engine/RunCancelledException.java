package at.fhcampus.flowblocks.engine;

/** Thrown when a run notices its cancellation signal. */
public class RunCancelledException extends RuntimeException {
    public RunCancelledException(String runId) {
        super("Run " + runId + " was cancelled");
    }
}
