package at.fhcampus.flowblocks.engine;

public enum RunStatus {
    PENDING, RUNNING, SUCCEEDED, FAILED, CANCELLED;

    public boolean terminal() {
        return this == SUCCEEDED || this == FAILED || this == CANCELLED;
    }
}
