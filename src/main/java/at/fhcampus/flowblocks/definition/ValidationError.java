package at.fhcampus.flowblocks.definition;

/** One problem found in a definition. {@code path} points to the step, e.g. "loop1/validate". */
public record ValidationError(String path, String message) {
    @Override
    public String toString() {
        return (path == null || path.isEmpty() ? "workflow" : path) + ": " + message;
    }
}
