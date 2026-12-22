package at.fhcampus.flowblocks.core;

import at.fhcampus.flowblocks.definition.StepDefinition;

/** One step execution as seen by an interceptor. */
public interface StepInvocation {

    Block block();

    StepDefinition step();

    StepContext context();

    /** True when the run was started as a dry run ("compute everything, change nothing"). */
    boolean dryRun();

    /** Calls the next interceptor, or the block itself at the end of the chain. */
    void proceed() throws Exception;
}
