package at.fhcampus.flowblocks.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * What a block sees while it runs: its parameters, the shared run variables and engine services.
 *
 * <p>Text parameters may contain placeholders: {@code ${var:name}} is replaced by a run variable,
 * {@code ${secret:NAME}} by a secret (environment variable by default). Secrets are never logged.
 */
public interface StepContext {

    String runId();

    String stepId();

    /** Position in the tree, e.g. "loop1/validate". Used in events and error reports. */
    String stepPath();

    /** 1 for the first try, 2+ when the step is retried. */
    int attempt();

    // ---- parameters (defaults from the BlockSpec are applied, placeholders resolved) ----

    String text(String name);

    double number(String name);

    default int integer(String name) {
        return (int) number(name);
    }

    boolean bool(String name);

    /** Comma separated parameter as trimmed list, empty entries removed. */
    List<String> list(String name);

    /** The parameter exactly as stored in the definition (e.g. a list of rules), default applied, nothing resolved. */
    Object raw(String name);

    /** Replaces {@code ${var:..}} and {@code ${secret:..}} placeholders in any text. */
    String resolve(String text);

    /** The run's reference date for date functions such as daysSince (configurable for reproducible runs). */
    java.time.LocalDate today();

    // ---- run variables (shared by all steps of one run) ----

    Object get(String variable);

    /** Setting {@code null} removes the variable. */
    void set(String variable, Object value);

    /** A variable that must hold a list of records (e.g. produced by "csv.read"). */
    List<Map<String, Object>> records(String variable);

    // ---- services ----

    /** Resolves a file parameter against the engine's working directory. */
    Path resolvePath(String file);

    /** Adds a LOG event to the run. */
    void log(String message);

    /** Throws if the run was cancelled. Long-running blocks should call this regularly. */
    void checkCancelled();

    /** Cancellation-aware sleep. */
    void sleep(long millis) throws InterruptedException;

    /** The nested steps of this step as defined (used by decide to pick a branch). */
    List<at.fhcampus.flowblocks.definition.StepDefinition> children();

    /** Read-only view of all run variables (used by conditions on variables). */
    Map<String, Object> variables();

    /** Runs the nested steps of a container block once (used by repeat / if). */
    void runChildren();

    /** True when the run is a dry run. Blocks with side effects are skipped by the engine in that case. */
    boolean dryRun();

    /** Publishes an event; workflows with a matching trigger start and receive the payload as variables. */
    void emit(String name, Map<String, Object> payload);

    /** Reads records through the data source chosen by the location's scheme or file extension. */
    List<Map<String, Object>> readData(String location) throws Exception;

    /** Writes through the data sink chosen by the location's scheme or file extension. */
    int writeData(String location, Object value) throws Exception;

    /** Runs the given steps as if they were nested in this step (used by My Blocks). */
    void runSteps(List<at.fhcampus.flowblocks.definition.StepDefinition> steps);
}
