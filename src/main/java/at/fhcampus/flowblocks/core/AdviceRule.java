package at.fhcampus.flowblocks.core;

import at.fhcampus.flowblocks.definition.WorkflowDefinition;

import java.util.List;

/**
 * Domain knowledge a block pack contributes to the assistant, e.g.
 * "normalize the key field before removing duplicates". Rules only look at the definition,
 * they never run it.
 */
@FunctionalInterface
public interface AdviceRule {

    List<Hint> check(WorkflowDefinition definition, BlockRegistry registry);
}
