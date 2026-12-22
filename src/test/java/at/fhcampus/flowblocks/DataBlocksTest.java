package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunStatus;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import com.fasterxml.jackson.core.type.TypeReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataBlocksTest {

    @TempDir
    Path dir;

    private WorkflowEngine engine;

    @BeforeEach
    void setUp() throws Exception {
        engine = new WorkflowEngine(TestSupport.registry(), EngineConfig.defaults().withWorkDir(dir));
        Files.createDirectories(dir.resolve("examples"));
        Files.copy(Path.of("examples/registrations.csv"), dir.resolve("examples/registrations.csv"));
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    private List<Map<String, Object>> readJson(String file) throws Exception {
        return WorkflowJson.MAPPER.readValue(dir.resolve(file).toFile(), new TypeReference<>() { });
    }

    @Test
    void examplePipelineProducesCleanAndRejectedRecords() throws Exception {
        WorkflowDefinition def = WorkflowJson.read(Path.of("examples/clean-registrations.json"));
        Run run = engine.runAndWait(def);
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));

        List<Map<String, Object>> clean = readJson("out/clean_registrations.json");
        List<String> emails = clean.stream().map(r -> (String) r.get("email")).toList();
        assertEquals(List.of("anna.huber@example.at", "ben.gruber@example.at",
                "eva.moser@example.at", "gerhard.pichler@example.at"), emails);
        assertEquals("Software Design, Advanced", clean.get(2).get("course"), "quoted CSV field with comma");

        List<Map<String, Object>> rejected = readJson("out/rejected.json");
        assertEquals(3, rejected.size());
        assertTrue(rejected.stream().anyMatch(r -> "invalid e-mail in email".equals(r.get("_reason"))));
        assertTrue(rejected.stream().anyMatch(r -> "missing name".equals(r.get("_reason"))));
    }

    @Test
    void missingCsvFileGivesTraceableError() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("wf", List.of(step("read", "csv.read", "file", "nope.csv"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals("read", run.failure().stepPath());
        assertEquals("NoSuchFileException", run.failure().errorType());
        assertTrue(run.failure().message().contains("nope.csv"));
    }

    @Test
    void validateCanFailOnFirstInvalidRecord() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("wf", List.of(
                step("read", "csv.read", "file", "examples/registrations.csv"),
                step("check", "records.validate", "required", "name, email", "onInvalid", "fail"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("record 4 is invalid: missing email"), run.failure().message());
    }

    @Test
    void usingAVariableThatDoesNotExistExplainsTheProblem() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("wf", List.of(step("d", "records.dedupe", "by", "email"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("variable 'records' does not exist"));
    }

    @Test
    void filterAndNormalizeWork() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("wf", List.of(
                step("read", "csv.read", "file", "examples/registrations.csv"),
                step("only_sde", "records.filter", "field", "course", "operator", "=", "value", "SDE"),
                step("names", "records.normalize", "field", "name", "ops", "trim, capitalize"),
                step("dedupe", "records.dedupe", "by", "name"),
                step("write", "json.write", "file", "out/sde.json"))));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        List<Object> names = readJson("out/sde.json").stream().map(r -> r.get("name")).toList();
        assertEquals(List.of("Anna Huber", "Ben Gruber", "David Bauer", "", "Gerhard Pichler"), names);
    }

    @Test
    void unknownNormalizeOperationIsReported() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("wf", List.of(
                step("read", "csv.read", "file", "examples/registrations.csv"),
                step("n", "records.normalize", "field", "email", "ops", "reverse"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("unknown operation 'reverse'"));
    }
}
