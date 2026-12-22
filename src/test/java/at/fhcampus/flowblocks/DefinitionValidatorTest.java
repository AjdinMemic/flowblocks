package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.ErrorPolicy;
import at.fhcampus.flowblocks.definition.ValidationError;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static at.fhcampus.flowblocks.TestSupport.record;
import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefinitionValidatorTest {

    private final DefinitionValidator validator = new DefinitionValidator(TestSupport.registry());

    private List<ValidationError> validate(WorkflowDefinition def) {
        return validator.validate(def);
    }

    private static boolean hasError(List<ValidationError> errors, String path, String fragment) {
        return errors.stream().anyMatch(e -> e.path().equals(path) && e.message().contains(fragment));
    }

    @Test
    void exampleWorkflowsAreValid() throws Exception {
        assertEquals(List.of(), validate(WorkflowJson.read(Path.of("examples/clean-registrations.json"))));
        assertEquals(List.of(), validate(WorkflowJson.read(Path.of("examples/retry-demo.json"))));
    }

    @Test
    void reportsUnknownBlockType() {
        var errors = validate(WorkflowDefinition.of("wf", List.of(step("a", "does.not.exist"))));
        assertTrue(hasError(errors, "a", "unknown block type 'does.not.exist'"), errors.toString());
    }

    @Test
    void reportsMissingRequiredParameter() {
        var errors = validate(WorkflowDefinition.of("wf", List.of(step("read", "csv.read"))));
        assertTrue(hasError(errors, "read", "parameter 'file' is required"), errors.toString());
    }

    @Test
    void defaultValueSatisfiesRequiredParameter() {
        // "times" is required but has default 3
        var errors = validate(WorkflowDefinition.of("wf", List.of(step("loop", "repeat"))));
        assertEquals(List.of(), errors);
    }

    @Test
    void reportsDuplicateIdsAlsoInNestedSteps() {
        var loop = step("loop", "repeat", "times", 2).withChildren(List.of(record("x", "1")));
        var errors = validate(WorkflowDefinition.of("wf", List.of(record("x", "0"), loop)));
        assertTrue(hasError(errors, "loop/x", "duplicate step id 'x'"), errors.toString());
    }

    @Test
    void checksParameterTypes() {
        var errors = validate(WorkflowDefinition.of("wf", List.of(
                step("w", "wait", "ms", "soon"),
                step("f", "if", "variable", "x", "operator", "~~"))));
        assertTrue(hasError(errors, "w", "must be a number"), errors.toString());
        assertTrue(hasError(errors, "f", "must be one of"), errors.toString());
    }

    @Test
    void placeholdersAreCheckedAtRuntimeOnly() {
        var errors = validate(WorkflowDefinition.of("wf", List.of(step("w", "wait", "ms", "${var:delay}"))));
        assertEquals(List.of(), errors);
    }

    @Test
    void reportsUnknownParameterAsTypoProtection() {
        var errors = validate(WorkflowDefinition.of("wf", List.of(step("r", "csv.read", "file", "a.csv", "fiel", "b"))));
        assertTrue(hasError(errors, "r", "unknown parameter 'fiel'"), errors.toString());
    }

    @Test
    void onlyContainerBlocksMayHaveChildren() {
        var bad = record("a", "1").withChildren(List.of(record("b", "2")));
        var errors = validate(WorkflowDefinition.of("wf", List.of(bad)));
        assertTrue(hasError(errors, "a", "cannot contain nested steps"), errors.toString());
    }

    @Test
    void reportsWorkflowLevelProblems() {
        var errors = validate(new WorkflowDefinition("", null, null, ErrorPolicy.retry(-1, 0, null), List.of()));
        assertTrue(hasError(errors, "", "workflow id is required"));
        assertTrue(hasError(errors, "", "workflow has no steps"));
        assertTrue(hasError(errors, "", "retries must be >= 0"));
    }
}
