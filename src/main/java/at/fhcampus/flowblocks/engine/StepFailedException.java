package at.fhcampus.flowblocks.engine;

/** Thrown inside the engine when a step fails with policy STOP; ends the run as FAILED. */
public class StepFailedException extends RuntimeException {

    private final StepFailure failure;

    public StepFailedException(StepFailure failure, Throwable cause) {
        super(failure.toString(), cause);
        this.failure = failure;
    }

    public StepFailure failure() {
        return failure;
    }
}
