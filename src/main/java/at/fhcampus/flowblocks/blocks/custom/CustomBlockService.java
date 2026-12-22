package at.fhcampus.flowblocks.blocks.custom;

import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.definition.CustomBlockDefinition;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.InvalidDefinitionException;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.definition.ValidationError;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.store.WorkflowRepository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Creates, validates, stores and registers My Blocks. Stored as {@code <dir>/<type>.json};
 * with {@code dir == null} everything stays in memory (tests).
 */
public final class CustomBlockService {

    private static final Pattern TYPE = Pattern.compile("my\\.[a-z0-9][a-z0-9-]{0,40}");
    private static final Pattern PARAM_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,30}");

    private final BlockRegistry registry;
    private final WorkflowRepository workflows;
    private final Path dir;
    private final Map<String, CustomBlockDefinition> definitions = new ConcurrentSkipListMap<>();

    public CustomBlockService(BlockRegistry registry, WorkflowRepository workflows, Path dir) {
        this.registry = registry;
        this.workflows = workflows;
        this.dir = dir;
    }

    public List<CustomBlockDefinition> all() {
        return new ArrayList<>(definitions.values());
    }

    public Optional<CustomBlockDefinition> find(String type) {
        return Optional.ofNullable(definitions.get(type));
    }

    /** Validates and registers (or replaces) a block. Throws InvalidDefinitionException with all problems. */
    public synchronized CustomBlockDefinition define(CustomBlockDefinition def) {
        List<ValidationError> errors = validate(def);
        if (!errors.isEmpty()) {
            throw new InvalidDefinitionException(errors);
        }
        registry.replaceCustom(new CompositeBlock(def));
        definitions.put(def.type(), def);
        persist(def);
        return def;
    }

    public synchronized void delete(String type) {
        if (!definitions.containsKey(type)) {
            throw new IllegalArgumentException("no block '" + type + "'");
        }
        List<String> users = new ArrayList<>();
        for (WorkflowDefinition w : workflows.findAll()) {
            if (uses(w.steps(), type)) users.add("workflow " + w.id());
        }
        for (CustomBlockDefinition d : definitions.values()) {
            if (!d.type().equals(type) && uses(d.steps(), type)) users.add("block " + d.type());
        }
        if (!users.isEmpty()) {
            throw new IllegalStateException("'" + type + "' is still used in: " + String.join(", ", users));
        }
        definitions.remove(type);
        registry.unregister(type);
        if (dir != null) {
            try {
                Files.deleteIfExists(dir.resolve(type + ".json"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** Loads all stored blocks. Blocks that use other My Blocks are registered after them. */
    public List<String> loadAll() {
        List<String> problems = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) {
            return problems;
        }
        List<CustomBlockDefinition> pending = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                try {
                    pending.add(WorkflowJson.MAPPER.readValue(f.toFile(), CustomBlockDefinition.class));
                } catch (IOException e) {
                    problems.add(f.getFileName() + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        boolean progress = true;
        while (!pending.isEmpty() && progress) {
            progress = false;
            for (var it = pending.iterator(); it.hasNext(); ) {
                CustomBlockDefinition d = it.next();
                if (validate(d).isEmpty()) {
                    registry.replaceCustom(new CompositeBlock(d));
                    definitions.put(d.type(), d);
                    it.remove();
                    progress = true;
                }
            }
        }
        pending.forEach(d -> problems.add(d.type() + ": " + validate(d)));
        return problems;
    }

    // ------------------------------------------------------------------ validation

    public List<ValidationError> validate(CustomBlockDefinition def) {
        List<ValidationError> errors = new ArrayList<>();
        if (def.type() == null || !TYPE.matcher(def.type()).matches()) {
            errors.add(new ValidationError("", "block id must look like my.some-name (lowercase letters, digits, '-')"));
            return errors;
        }
        if (registry.find(def.type()).filter(b -> !(b instanceof CompositeBlock)).isPresent()) {
            errors.add(new ValidationError("", "'" + def.type() + "' is a built-in block"));
        }
        if (def.label() == null || def.label().isBlank()) {
            errors.add(new ValidationError("", "label is required, e.g. clean emails in {list}"));
        }
        if (def.steps().isEmpty()) {
            errors.add(new ValidationError("", "a block needs at least one step inside"));
        }
        Set<String> declared = new HashSet<>();
        for (CustomBlockDefinition.Param p : def.params()) {
            if (p.name() == null || !PARAM_NAME.matcher(p.name()).matches()) {
                errors.add(new ValidationError("", "invalid parameter name '" + p.name() + "'"));
            } else if (!declared.add(p.name())) {
                errors.add(new ValidationError("", "parameter '" + p.name() + "' is declared twice"));
            }
        }
        for (String used : CompositeBlock.usedParams(def.steps())) {
            if (!declared.contains(used)) {
                errors.add(new ValidationError("", "${param:" + used + "} is used but '" + used + "' is not a parameter of the block"));
            }
        }
        if (containsItself(def.type(), def.steps(), new HashSet<>())) {
            errors.add(new ValidationError("", "the block would contain itself"));
            return errors;
        }
        errors.addAll(new DefinitionValidator(registry).validate(WorkflowDefinition.of(def.type(), def.steps())));
        return errors;
    }

    private boolean containsItself(String type, List<StepDefinition> steps, Set<String> visited) {
        for (StepDefinition s : steps) {
            if (type.equals(s.type())) return true;
            CustomBlockDefinition inner = definitions.get(s.type());
            if (inner != null && visited.add(inner.type()) && containsItself(type, inner.steps(), visited)) return true;
            if (containsItself(type, s.children(), visited)) return true;
        }
        return false;
    }

    private static boolean uses(List<StepDefinition> steps, String type) {
        return steps.stream().anyMatch(s -> type.equals(s.type()) || uses(s.children(), type));
    }

    private void persist(CustomBlockDefinition def) {
        if (dir == null) return;
        try {
            Files.createDirectories(dir);
            WorkflowJson.MAPPER.writeValue(dir.resolve(def.type() + ".json").toFile(), def);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
