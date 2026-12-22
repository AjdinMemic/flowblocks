package at.fhcampus.flowblocks.engine;

/**
 * Traceable description of a failed step: where (path, block type), what (exception, message),
 * and how often it was tried.
 */
public record StepFailure(String stepPath, String stepId, String blockType, String errorType,
                          String message, int attempts) {

    @Override
    public String toString() {
        return "Step '" + stepPath + "' (" + blockType + ") failed after " + attempts + " attempt(s): "
                + errorType + ": " + message;
    }
}
