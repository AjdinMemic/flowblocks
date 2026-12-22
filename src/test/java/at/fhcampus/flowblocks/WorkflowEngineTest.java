package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.definition.ErrorPolicy;
import at.fhcampus.flowblocks.definition.InvalidDefinitionException;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunEvent;
import at.fhcampus.flowblocks.engine.RunStatus;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static at.fhcampus.flowblocks.TestSupport.record;
import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowEngineTest {

    private WorkflowEngine engine;

    @BeforeEach
    void setUp() {
        EngineConfig config = EngineConfig.defaults().withSecrets(Map.of("API_TOKEN", "s3cr3t")::get);
        engine = new WorkflowEngine(TestSupport.registry(), config);
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    private Run run(StepDefinition... steps) throws InterruptedException {
        return engine.runAndWait(WorkflowDefinition.of("test", List.of(steps)));
    }

    private static Object trace(Run run) {
        return run.variables().get("trace");
    }

    @Test
    void executesStepsInDefinitionOrderWithTheirParameters() throws Exception {
        Run run = run(record("a", "first"), record("b", "second"), record("c", "third"));
        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertEquals(List.of("first", "second", "third"), trace(run));
    }

    @Test
    void sameEngineRunsDifferentOrderWithoutCodeChanges() throws Exception {
        Run run = run(record("c", "third"), record("a", "first"));
        assertEquals(List.of("third", "first"), trace(run));
    }

    @Test
    void disabledStepsAreSkippedAndLogged() throws Exception {
        Run run = run(record("a", "1"), record("b", "2").withEnabled(false), record("c", "3"));
        assertEquals(List.of("1", "3"), trace(run));
        assertTrue(run.events().stream().anyMatch(e -> e.type() == RunEvent.Type.STEP_DISABLED && "b".equals(e.stepId())));
    }

    @Test
    void stopPolicyFailsRunWithTraceableError() throws Exception {
        Run run = run(record("a", "1"), step("boom", "fail", "message", "disk full"), record("c", "3"));
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals(List.of("1"), trace(run));
        assertEquals("boom", run.failure().stepPath());
        assertEquals("fail", run.failure().blockType());
        assertEquals("disk full", run.failure().message());
        assertEquals("IllegalStateException", run.failure().errorType());
        assertTrue(run.events().stream().anyMatch(e -> e.type() == RunEvent.Type.STEP_FAILED));
    }

    @Test
    void skipPolicyRecordsWarningAndContinues() throws Exception {
        Run run = run(record("a", "1"), step("boom", "fail").withOnError(ErrorPolicy.SKIP), record("c", "3"));
        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertEquals(List.of("1", "3"), trace(run));
        assertEquals(1, run.warnings().size());
        assertEquals("boom", run.warnings().get(0).stepId());
    }

    @Test
    void workflowDefaultPolicyAppliesWhenStepHasNone() throws Exception {
        var def = new WorkflowDefinition("wf", "wf", null, ErrorPolicy.SKIP,
                List.of(step("boom", "fail"), record("after", "ok")));
        Run run = engine.runAndWait(def);
        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertEquals(List.of("ok"), trace(run));
    }

    @Test
    void retryPolicyRepeatsUntilSuccess() throws Exception {
        var flaky = step("flaky", "fail", "attempts", 2).withOnError(ErrorPolicy.retry(3, 0, null));
        Run run = run(flaky);
        assertEquals(RunStatus.SUCCEEDED, run.status());
        long retries = run.events().stream().filter(e -> e.type() == RunEvent.Type.STEP_RETRY).count();
        assertEquals(2, retries);
    }

    @Test
    void exhaustedRetriesFallBackToConfiguredAction() throws Exception {
        var stop = step("s", "fail").withOnError(ErrorPolicy.retry(1, 0, ErrorPolicy.Action.STOP));
        Run failed = run(stop);
        assertEquals(RunStatus.FAILED, failed.status());
        assertEquals(2, failed.failure().attempts());

        var skip = step("s", "fail").withOnError(ErrorPolicy.retry(1, 0, ErrorPolicy.Action.SKIP));
        Run continued = run(skip, record("after", "ok"));
        assertEquals(RunStatus.SUCCEEDED, continued.status());
        assertEquals(List.of("ok"), trace(continued));
    }

    @Test
    void repeatRunsNestedStepsAndSetsCounter() throws Exception {
        var loop = step("loop", "repeat", "times", 3, "counter", "i")
                .withChildren(List.of(record("r", "round ${var:i}")));
        Run run = run(loop);
        assertEquals(List.of("round 1", "round 2", "round 3"), trace(run));
    }

    @Test
    void ifRunsChildrenOnlyWhenConditionHolds() throws Exception {
        Run run = run(
                step("set", "var.set", "name", "count", "value", "5"),
                step("big", "if", "variable", "count", "operator", ">", "value", "3")
                        .withChildren(List.of(record("yes", "big"))),
                step("small", "if", "variable", "count", "operator", "<", "value", "3")
                        .withChildren(List.of(record("no", "small"))));
        assertEquals(List.of("big"), trace(run));
    }

    @Test
    void failureInsideNestedStepReportsFullPath() throws Exception {
        var loop = step("loop", "repeat", "times", 2).withChildren(List.of(step("inner", "fail")));
        Run run = run(loop);
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals("loop/inner", run.failure().stepPath());
    }

    @Test
    void variablesAndSecretsAreResolvedInParameters() throws Exception {
        Run run = run(
                step("v", "var.set", "name", "user", "value", "anna"),
                step("c", "var.change", "name", "n", "by", 2),
                record("r", "${var:user}:${var:n}:${secret:API_TOKEN}"));
        assertEquals(List.of("anna:2:s3cr3t"), trace(run));
    }

    @Test
    void missingSecretFailsTheStepWithClearMessage() throws Exception {
        Run run = run(record("r", "${secret:NOPE}"));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("secret 'NOPE' is not configured"));
    }

    @Test
    void runCanBeCancelledWhileWaiting() throws Exception {
        Run run = engine.start(WorkflowDefinition.of("slow",
                List.of(step("w", "wait", "ms", 10_000), record("never", "x"))));
        // wait until the wait step has started
        long deadline = System.currentTimeMillis() + 2000;
        while (run.events().stream().noneMatch(e -> e.type() == RunEvent.Type.STEP_STARTED)
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(engine.cancel(run.id()));
        assertTrue(run.await(2, TimeUnit.SECONDS), "run should stop quickly after cancel");
        assertEquals(RunStatus.CANCELLED, run.status());
        assertNull(trace(run));
        assertFalse(engine.cancel(run.id()), "cancelling a finished run returns false");
    }

    @Test
    void invalidDefinitionIsRejectedBeforeExecution() {
        var ex = assertThrows(InvalidDefinitionException.class,
                () -> engine.start(WorkflowDefinition.of("wf", List.of(step("x", "nope")))));
        assertEquals(1, ex.errors().size());
    }

    @Test
    void listenerReceivesEventsInOrder() throws Exception {
        List<RunEvent.Type> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
        engine.runAndWait(WorkflowDefinition.of("wf", List.of(record("a", "1"))), e -> seen.add(e.type()));
        assertEquals(List.of(RunEvent.Type.RUN_STARTED, RunEvent.Type.STEP_STARTED,
                RunEvent.Type.STEP_SUCCEEDED, RunEvent.Type.RUN_SUCCEEDED), seen);
    }

    @Test
    void blockPacksAreDiscoveredViaServiceLoader() {
        BlockRegistry registry = BlockRegistry.withDiscoveredPacks();
        assertTrue(registry.find("csv.read").isPresent());
        assertTrue(registry.find("repeat").isPresent());
    }

    @Test
    void duplicateBlockTypesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new BlockRegistry().register(new TestSupport.RecordBlock()).register(new TestSupport.RecordBlock()));
    }

    @Test
    void snapshotSummarizesListsBySize() throws Exception {
        Run run = run(record("a", "1"), record("b", "2"));
        assertNotNull(run.snapshot());
        assertEquals("list (2 items)", run.snapshot().variables().get("trace"));
    }
}
