package at.fhcampus.flowblocks.core;

/**
 * A reusable processing step ("Baustein"). Implement this interface and register it
 * (directly or via a {@link BlockPack}) to extend the engine - no engine code changes needed.
 *
 * <p>Blocks should be stateless: all per-run state lives in the {@link StepContext}.
 */
public interface Block {

    BlockSpec spec();

    /**
     * Executes the block. Throw any exception to signal failure; the engine applies the
     * step's error policy (stop / skip / retry) and records a traceable error.
     */
    void execute(StepContext ctx) throws Exception;

    default String type() {
        return spec().type();
    }

    /**
     * True if the block changes something outside the run (writes files, sends messages, emits events).
     * In a dry run such blocks are skipped, everything else is computed as usual.
     */
    default boolean hasSideEffects() {
        return false;
    }

    /**
     * Structural checks a block wants on its own step, e.g. "only when/otherwise inside decide".
     * Called by the validator before anything runs; return one message per problem.
     *
     * @param parentType type of the enclosing step, or null at the top level
     */
    default java.util.List<String> validateStep(at.fhcampus.flowblocks.definition.StepDefinition step, String parentType) {
        return java.util.List.of();
    }

    /**
     * For blocks that are made of other steps (My Blocks): the inner steps with these parameters filled in.
     * Lets the assistant follow the data flow through the block without running it. Normal blocks return nothing.
     */
    default java.util.List<at.fhcampus.flowblocks.definition.StepDefinition> expand(java.util.Map<String, Object> params) {
        return java.util.List.of();
    }
}
