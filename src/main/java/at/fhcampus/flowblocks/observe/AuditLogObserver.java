package at.fhcampus.flowblocks.observe;

import at.fhcampus.flowblocks.core.RunObserver;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.RunEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Appends selected run events as JSON lines (one JSON object per line) to a file: a permanent audit trail.
 * Which events are recorded is configurable (empty set = all).
 */
public final class AuditLogObserver implements RunObserver {

    private final Path file;
    private final Set<RunEvent.Type> types;

    public AuditLogObserver(Path file, Set<RunEvent.Type> types) {
        this.file = file;
        this.types = types == null ? Set.of() : Set.copyOf(types);
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void onEvent(String workflowId, String runId, RunEvent e) {
        if (!types.isEmpty() && !types.contains(e.type())) return;
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("time", e.time());
        line.put("workflow", workflowId);
        line.put("run", runId);
        line.put("type", e.type());
        if (e.stepPath() != null) line.put("step", e.stepPath());
        if (e.message() != null) line.put("message", e.message());
        try {
            Files.writeString(file, WorkflowJson.MAPPER.writer().without(com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT).writeValueAsString(line) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
