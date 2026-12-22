package at.fhcampus.flowblocks.store;

import at.fhcampus.flowblocks.definition.WorkflowDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;

public final class InMemoryWorkflowRepository implements WorkflowRepository {

    private final Map<String, WorkflowDefinition> store = new ConcurrentSkipListMap<>();

    @Override
    public void save(WorkflowDefinition definition) {
        store.put(definition.id(), definition);
    }

    @Override
    public Optional<WorkflowDefinition> find(String id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<WorkflowDefinition> findAll() {
        return new ArrayList<>(store.values());
    }

    @Override
    public boolean delete(String id) {
        return store.remove(id) != null;
    }
}
