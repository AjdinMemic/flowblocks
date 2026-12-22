package at.fhcampus.flowblocks.core;

/** Kinds of block parameters. The UI picks the input widget from this, the validator checks values against it. */
public enum ParamType {
    TEXT, NUMBER, BOOLEAN, CHOICE, LIST,
    /** A condition or value in the FlowBlocks expression language, e.g. {@code amount > 10}. */
    EXPRESSION,
    /** A list of rules: {@code [{"name": "...", "when": "...", "then": "a = 1; b = 2"}]}. */
    RULES
}
