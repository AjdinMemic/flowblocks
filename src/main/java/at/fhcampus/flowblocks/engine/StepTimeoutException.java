package at.fhcampus.flowblocks.engine;

/** A step ran longer than its timeoutMs. Treated like any step failure, so retry/skip policies apply. */
public class StepTimeoutException extends RuntimeException {
    public StepTimeoutException(long ms) {
        super("step did not finish within " + ms + " ms");
    }
}
