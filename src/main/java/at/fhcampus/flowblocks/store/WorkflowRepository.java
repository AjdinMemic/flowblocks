package at.fhcampus.flowblocks.store;

import at.fhcampus.flowblocks.definition.WorkflowDefinition;

import java.util.List;
import java.util.Optional;

/** Persistence for workflow definitions. */
public interface WorkflowRepository {

    void save(WorkflowDefinition definition);

    Optional<WorkflowDefinition> find(String id);

    List<WorkflowDefinition> findAll();

    boolean delete(String id);
}
