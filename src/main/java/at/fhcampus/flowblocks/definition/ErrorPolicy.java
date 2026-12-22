package at.fhcampus.flowblocks.definition;

/**
 * What happens when a step throws.
 *
 * <ul>
 *   <li>STOP  - the run fails (default)</li>
 *   <li>SKIP  - the error is recorded as warning, the run continues with the next step</li>
 *   <li>RETRY - the step is repeated up to {@code retries} times, waiting {@code backoffMs};
 *               if it still fails, {@code fallback} (STOP or SKIP) applies</li>
 * </ul>
 */
public record ErrorPolicy(Action action, Integer retries, Long backoffMs, Action fallback) {

    public enum Action { STOP, SKIP, RETRY }

    public static final ErrorPolicy STOP = new ErrorPolicy(Action.STOP, 0, 0L, null);
    public static final ErrorPolicy SKIP = new ErrorPolicy(Action.SKIP, 0, 0L, null);

    public ErrorPolicy {
        action = action == null ? Action.STOP : action;
        retries = retries == null ? (action == Action.RETRY ? 2 : 0) : retries;
        backoffMs = backoffMs == null ? 0L : backoffMs;
        fallback = fallback == Action.RETRY ? Action.STOP : fallback;
    }

    public static ErrorPolicy retry(int retries, long backoffMs, Action fallback) {
        return new ErrorPolicy(Action.RETRY, retries, backoffMs, fallback);
    }

    public int maxAttempts() {
        return action == Action.RETRY ? retries + 1 : 1;
    }

    /** Action applied once all attempts failed. */
    public Action finalAction() {
        if (action != Action.RETRY) {
            return action;
        }
        return fallback == null ? Action.STOP : fallback;
    }
}
