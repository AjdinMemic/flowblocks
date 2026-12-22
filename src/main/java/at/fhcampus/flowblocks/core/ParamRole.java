package at.fhcampus.flowblocks.core;

/**
 * How a parameter relates to run variables. Lets the assistant follow the data flow
 * ("step X uses 'records', but nothing creates it before") without running the workflow.
 */
public enum ParamRole {
    /** A plain value (number, text, choice). */
    VALUE,
    /** Names a variable the block reads. */
    READS,
    /** Names a variable the block creates or overwrites. */
    WRITES,
    /** Names a variable the block reads and replaces (e.g. filters a list in place). */
    UPDATES
}
