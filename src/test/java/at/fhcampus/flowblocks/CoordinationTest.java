package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.coordination.TriggerService;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunEvent;
import at.fhcampus.flowblocks.engine.RunStatus;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import at.fhcampus.flowblocks.store.InMemoryWorkflowRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static at.fhcampus.flowblocks.TestSupport.record;
import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Challenge 3: choreography (events + triggers) and saga-style compensation in the orchestrator. */
class CoordinationTest {

    @TempDir
    Path dir;

    private WorkflowEngine engine;
    private InMemoryWorkflowRepository workflows;
    private TriggerService triggers;

    @BeforeEach
    void setUp() throws Exception {
        engine = new WorkflowEngine(TestSupport.registry(), EngineConfig.defaults().withWorkDir(dir));
        workflows = new InMemoryWorkflowRepository();
        triggers = new TriggerService(engine, workflows);
        Files.createDirectories(dir.resolve("examples"));
        Files.copy(Path.of("examples/open-items.csv"), dir.resolve("examples/open-items.csv"));
    }

    @AfterEach
    void tearDown() {
        triggers.close();
        engine.close();
    }

    private static WorkflowDefinition listening(String id, String event, StepDefinition... steps) {
        return new WorkflowDefinition(id, id, null, null, List.of(steps), List.of(new WorkflowDefinition.Trigger(event, null)));
    }

    /** Waits until a run of the workflow has finished (triggered runs are asynchronous). */
    private Run awaitRunOf(String workflowId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            for (var s : engine.recentRuns(50)) {
                if (s.workflowId().equals(workflowId) && s.status().terminal()) return engine.run(s.id()).orElseThrow();
            }
            Thread.sleep(20);
        }
        throw new AssertionError("no finished run of " + workflowId);
    }

    // ---------------------------------------------------------------- choreography

    @Test
    void emittedEventStartsListeningWorkflowWithPayload() throws Exception {
        workflows.save(listening("receiver", "order.*",
                record("got", "${var:event} from ${var:eventSource}: ${var:total}")));
        Run sender = engine.runAndWait(WorkflowDefinition.of("sender", List.of(
                step("t", "var.set", "name", "total", "value", "42"),
                step("e", "emit", "name", "order.placed", "payload", "total"))));
        assertEquals(RunStatus.SUCCEEDED, sender.status(), String.valueOf(sender.failure()));
        Run receiver = awaitRunOf("receiver");
        assertEquals(List.of("order.placed from sender: 42"), receiver.variables().get("trace"));
        assertEquals("event order.placed", receiver.startedBy());
        var delivery = engine.events().recent().get(0);
        assertEquals("order.placed", delivery.event().name());
        assertEquals(1, delivery.startedRuns().size());
    }

    @Test
    void dunningRunTriggersCollectionHandover() throws Exception {
        workflows.save(WorkflowJson.read(Path.of("examples/collection-handover.json")));
        Run dunning = engine.runAndWait(WorkflowJson.read(Path.of("examples/dunning-run.json")));
        assertEquals(RunStatus.SUCCEEDED, dunning.status(), String.valueOf(dunning.failure()));
        Run handover = awaitRunOf("collection-handover");
        assertEquals(RunStatus.SUCCEEDED, handover.status(), String.valueOf(handover.failure()));
        String json = Files.readString(dir.resolve("out/collection-handover.json"));
        assertTrue(json.contains("Moser Handels KG") && !json.contains("Gruber"), "only level 3 is handed over");
    }

    @Test
    void eventCyclesStopAtTheDepthLimit() throws Exception {
        workflows.save(listening("ping", "ping", step("e", "emit", "name", "pong")));
        workflows.save(listening("pong", "pong", step("e", "emit", "name", "ping")));
        triggers.publish("ping", Map.of());
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline
                && engine.events().recent().stream().noneMatch(d -> d.note() != null && d.note().contains("deeper than"))) {
            Thread.sleep(20);
        }
        assertTrue(engine.events().recent().stream().anyMatch(d -> d.note() != null && d.note().contains("deeper than 5")));
        Thread.sleep(200);
        long runs = engine.recentRuns(100).size();
        assertTrue(runs <= TriggerService.MAX_DEPTH + 1, "bounded number of runs: " + runs);
    }

    @Test
    void externalEventsAndNonMatchingTriggers() throws Exception {
        workflows.save(listening("exact", "a.b", record("r", "${var:x}")));
        triggers.publish("a.bc", Map.of("x", "no"));
        triggers.publish("a.b", Map.of("x", "yes"));
        Run run = awaitRunOf("exact");
        assertEquals(List.of("yes"), run.variables().get("trace"));
        assertEquals(1, engine.recentRuns(10).size(), "a.bc did not match");
    }

    @Test
    void triggersAreValidated() {
        var validator = new DefinitionValidator(TestSupport.registry());
        String errors = validator.validate(new WorkflowDefinition("wf", "wf", null, null, List.of(record("a", "1")), List.of(
                new WorkflowDefinition.Trigger(null, null),
                new WorkflowDefinition.Trigger("bad name!", null),
                new WorkflowDefinition.Trigger(null, "2s"),
                new WorkflowDefinition.Trigger(null, "soon")))).toString();
        assertTrue(errors.contains("exactly one of 'on'"), errors);
        assertTrue(errors.contains("trigger event 'bad name!'"), errors);
        assertTrue(errors.contains("at least 5s"), errors);
        assertTrue(errors.contains("'soon' is not a duration"), errors);
        assertEquals(Duration.ofMinutes(5), TriggerService.parseDuration("5m"));
        assertEquals(Duration.ofSeconds(30), TriggerService.parseDuration("30"));
        assertThrows(IllegalArgumentException.class, () -> TriggerService.parseDuration("5 years"));
    }

    // ---------------------------------------------------------------- saga compensation

    @Test
    void failedRunUndoesCompletedStepsInReverseOrder() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("saga", List.of(
                step("w1", "data.write", "list", "items", "target", "json:out/a.json")
                        .withCompensate(List.of(step("u1", "file.delete", "path", "out/a.json"))),
                step("read", "csv.read", "file", "examples/open-items.csv", "into", "items"),
                step("w2", "data.write", "list", "items", "target", "json:out/b.json")
                        .withCompensate(List.of(step("u2", "file.delete", "path", "out/b.json"))),
                step("boom", "fail", "message", "mail server down"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals("w1", run.failure().stepId(), "w1 fails first: 'items' does not exist yet");
        assertFalse(run.compensated(), "nothing was completed before, so nothing to undo");

        Run saga = engine.runAndWait(WorkflowDefinition.of("saga2", List.of(
                step("read", "csv.read", "file", "examples/open-items.csv", "into", "items"),
                step("w1", "data.write", "list", "items", "target", "json:out/a.json")
                        .withCompensate(List.of(step("u1", "file.delete", "path", "out/a.json"))),
                step("w2", "data.write", "list", "items", "target", "json:out/b.json")
                        .withCompensate(List.of(step("u2", "file.delete", "path", "out/b.json"))),
                step("boom", "fail", "message", "mail server down"))));
        assertEquals(RunStatus.FAILED, saga.status());
        assertTrue(saga.compensated());
        assertFalse(Files.exists(dir.resolve("out/a.json")) || Files.exists(dir.resolve("out/b.json")), "both writes undone");
        List<String> order = saga.events().stream().filter(e -> e.type() == RunEvent.Type.STEP_SUCCEEDED)
                .map(RunEvent::stepPath).filter(p -> p.contains("/compensate/")).toList();
        assertEquals(List.of("w2/compensate/u2", "w1/compensate/u1"), order, "reverse order");
        assertEquals("boom", saga.failure().stepId(), "the original failure is still reported");
    }

    @Test
    void dunningRunCompensatesWhenSendingFailsForGood() throws Exception {
        String json = WorkflowJson.write(WorkflowJson.read(Path.of("examples/dunning-run.json")))
                .replace("\"failFirst\" : 1", "\"failFirst\" : 9");
        Run run = engine.runAndWait(WorkflowJson.parse(json));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.compensated());
        assertFalse(Files.exists(dir.resolve("out/letters")), "letters deleted again");
        assertFalse(Files.exists(dir.resolve("out/dunning-history.json")), "history deleted again");
    }

    @Test
    void compensationStepsAreValidatedLikeOthers() {
        String errors = new DefinitionValidator(TestSupport.registry()).validate(WorkflowDefinition.of("wf", List.of(
                record("a", "1").withCompensate(List.of(step("a", "nope")))))).toString();
        assertTrue(errors.contains("duplicate step id 'a'"), errors);
        assertTrue(errors.contains("unknown block type 'nope'"), errors);
    }

    @Test
    void deleteRefusesPathsOutsideTheWorkingDirectory() throws Exception {
        Run run = engine.runAndWait(WorkflowDefinition.of("wf", List.of(step("d", "file.delete", "path", "../outside"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("only paths inside the working directory"));
    }
}
