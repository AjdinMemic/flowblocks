package at.fhcampus.flowblocks.store;

import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Stores each workflow as {@code <dir>/<id>.json}. */
public final class FileWorkflowRepository implements WorkflowRepository {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final Path dir;

    public FileWorkflowRepository(Path dir) {
        this.dir = dir;
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean isSafeId(String id) {
        return id != null && SAFE_ID.matcher(id).matches();
    }

    private Path file(String id) {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("workflow id may only contain letters, digits, '-' and '_': " + id);
        }
        return dir.resolve(id + ".json");
    }

    @Override
    public void save(WorkflowDefinition definition) {
        try {
            Files.writeString(file(definition.id()), WorkflowJson.write(definition));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public Optional<WorkflowDefinition> find(String id) {
        if (!isSafeId(id)) {
            return Optional.empty();
        }
        Path f = file(id);
        if (!Files.exists(f)) {
            return Optional.empty();
        }
        try {
            return Optional.of(WorkflowJson.read(f));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public List<WorkflowDefinition> findAll() {
        List<WorkflowDefinition> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(p -> p.toString().endsWith(".json")).sorted().forEach(p -> {
                try {
                    out.add(WorkflowJson.read(p));
                } catch (IOException | IllegalArgumentException e) {
                    System.err.println("skipping unreadable workflow " + p + ": " + e.getMessage());
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    @Override
    public boolean delete(String id) {
        try {
            return isSafeId(id) && Files.deleteIfExists(file(id));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
