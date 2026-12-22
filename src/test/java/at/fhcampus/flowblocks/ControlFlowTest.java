package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.assist.WorkflowAdvisor;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunEvent;
import at.fhcampus.flowblocks.engine.RunStatus;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static at.fhcampus.flowblocks.TestSupport.record;
import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Challenge 2: branching (decide), no-match behaviour and bounded cycles (repeat until). */
class ControlFlowTest {

    @TempDir
    Path dir;

    private WorkflowEngine engine;

    @BeforeEach
    void setUp() {
        engine = new WorkflowEngine(TestSupport.registry(), EngineConfig.defaults().withWorkDir(dir));
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    private static StepDefinition when(String id, String condition, StepDefinition... body) {
        return step(id, "decide.when", "condition", condition).withChildren(List.of(body));
    }

    private static StepDefinition otherwise(String id, StepDefinition... body) {
        return StepDefinition.of(id, "decide.otherwise", Map.of()).withChildren(List.of(body));
    }

    private static StepDefinition decide(String noMatch, StepDefinition... branches) {
        return step("decide", "decide", "noMatch", noMatch).withChildren(List.of(branches));
    }

    private Run run(StepDefinition... steps) throws InterruptedException {
        return engine.runAndWait(WorkflowDefinition.of("wf", List.of(steps)));
    }

    private static StepDefinition setX(String value) {
        return step("set_x", "var.set", "name", "x", "value", value);
    }

    // ---------------------------------------------------------------- decide

    @Test
    void firstTrueBranchRunsAndOthersAreSkipped() throws Exception {
        Run run = run(setX("15"), decide("continue",
                when("small", "x < 10", record("a", "small")),
                when("medium", "x < 20", record("b", "medium")),
                when("also_true", "x < 100", record("c", "never: an earlier branch matched")),
                otherwise("rest", record("d", "rest"))));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        assertEquals(List.of("medium"), run.variables().get("trace"));
        assertTrue(run.events().stream().anyMatch(e -> "decide/medium/b".equals(e.stepPath())), "path shows the branch");
        assertFalse(run.events().stream().anyMatch(e -> e.stepPath() != null && e.stepPath().startsWith("decide/small/")));
    }

    @Test
    void otherwiseRunsWhenNoConditionIsTrue() throws Exception {
        Run run = run(setX("500"), decide("fail",
                when("small", "x < 10", record("a", "small")),
                otherwise("rest", record("b", "rest"))));
        assertEquals(List.of("rest"), run.variables().get("trace"));
    }

    @Test
    void noMatchContinueIsLoggedAndTheRunGoesOn() throws Exception {
        Run run = run(setX("500"), decide("continue", when("small", "x < 10", record("a", "small"))), record("after", "after"));
        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertEquals(List.of("after"), run.variables().get("trace"));
        assertTrue(run.events().stream().anyMatch(e -> e.type() == RunEvent.Type.LOG && "no branch matched, continuing".equals(e.message())));
    }

    @Test
    void noMatchFailStopsWithTraceableError() throws Exception {
        Run run = run(setX("500"), decide("fail", when("small", "x < 10", record("a", "small"))), record("after", "after"));
        assertEquals(RunStatus.FAILED, run.status());
        assertEquals("decide", run.failure().stepPath());
        assertTrue(run.failure().message().contains("no branch matched"));
        assertNull(run.variables().get("trace"));
    }

    @Test
    void conditionsOnUnknownVariablesFailWithTheAvailableNames() throws Exception {
        Run typo = run(setX("1"), decide("fail", when("t", "y > 0", record("r", "x"))));
        assertEquals(RunStatus.FAILED, typo.status());
        assertTrue(typo.failure().message().contains("unknown variable 'y'"), typo.failure().message());
        assertTrue(typo.failure().message().contains("available: x"), typo.failure().message());
    }

    @Test
    void decideStructureIsValidatedBeforeRunning() {
        var validator = new DefinitionValidator(TestSupport.registry());
        String errors = validator.validate(WorkflowDefinition.of("wf", List.of(
                decide("continue", otherwise("o1", record("a", "a")), when("w1", "true", record("b", "b")),
                        otherwise("o2", record("c", "c")), record("not_a_branch", "x")),
                when("stray", "true", record("d", "d")),
                step("empty", "decide")))).toString();
        assertTrue(errors.contains("'otherwise' must be the last branch"), errors);
        assertTrue(errors.contains("only one 'otherwise' branch"), errors);
        assertTrue(errors.contains("'not_a_branch' is not a branch"), errors);
        assertTrue(errors.contains("stray: 'when' can only be placed directly inside a 'decide' block"), errors);
        assertTrue(errors.contains("empty: add at least one 'when' branch"), errors);
    }

    @Test
    void assistantPointsOutTheNoMatchCase() {
        var advice = new WorkflowAdvisor(TestSupport.registry()).advise(WorkflowDefinition.of("wf", List.of(
                setX("1"), decide("continue", when("w", "x > 0", record("a", "a"))))));
        assertTrue(advice.hints().stream().anyMatch(h -> "decide".equals(h.stepId()) && h.message().contains("If no branch matches")),
                advice.hints().toString());
    }

    // ---------------------------------------------------------------- repeat until

    private static StepDefinition until(String condition, int max, String onLimit, StepDefinition... body) {
        return step("loop", "repeat.until", "condition", condition, "max", max, "onLimit", onLimit, "counter", "round")
                .withChildren(List.of(body));
    }

    @Test
    void repeatUntilStopsAsSoonAsTheConditionIsTrue() throws Exception {
        Run run = run(step("t", "var.set", "name", "total", "value", "0"),
                until("total >= 30", 10, "fail", step("add", "var.change", "name", "total", "by", 10), record("r", "${var:round}")));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        assertEquals(List.of("1", "2", "3"), run.variables().get("trace"));
    }

    @Test
    void repeatUntilRunsZeroTimesIfAlreadyTrue() throws Exception {
        Run run = run(step("t", "var.set", "name", "total", "value", "99"), until("total >= 30", 10, "fail", record("r", "x")));
        assertEquals(RunStatus.SUCCEEDED, run.status());
        assertNull(run.variables().get("trace"));
    }

    @Test
    void reachingTheLimitFailsOrContinuesAsConfigured() throws Exception {
        Run failed = run(step("t", "var.set", "name", "total", "value", "0"),
                until("total >= 100", 3, "fail", step("add", "var.change", "name", "total", "by", 1)));
        assertEquals(RunStatus.FAILED, failed.status());
        assertTrue(failed.failure().message().contains("still false after the maximum of 3 round(s)"), failed.failure().message());

        Run continued = run(step("t", "var.set", "name", "total", "value", "0"),
                until("total >= 100", 3, "continue", step("add", "var.change", "name", "total", "by", 1)), record("after", "after"));
        assertEquals(RunStatus.SUCCEEDED, continued.status());
        assertEquals(List.of("after"), continued.variables().get("trace"));
    }

    @Test
    void loopLimitMustBeBounded() {
        var validator = new DefinitionValidator(TestSupport.registry());
        String errors = validator.validate(WorkflowDefinition.of("wf", List.of(
                until("true", 0, "fail", record("r", "x"))))).toString();
        assertTrue(errors.contains("'max' must be between 1 and 10000"), errors);
        String missing = validator.validate(WorkflowDefinition.of("wf", List.of(
                step("loop", "repeat.until", "max", 5).withChildren(List.of(record("r", "x")))))).toString();
        assertTrue(missing.contains("parameter 'condition' is required"), missing);
    }

    // ---------------------------------------------------------------- examples

    @Test
    void dunningRunTakesActivityPathOrReviewPathDependingOnLimit() throws Exception {
        Files.createDirectories(dir.resolve("examples"));
        Files.copy(Path.of("examples/open-items.csv"), dir.resolve("examples/open-items.csv"));
        WorkflowDefinition def = WorkflowJson.read(Path.of("examples/dunning-run.json"));

        Run normal = engine.runAndWait(def);
        assertEquals(RunStatus.SUCCEEDED, normal.status(), String.valueOf(normal.failure()));
        assertTrue(Files.exists(dir.resolve("out/letters/1002_level2.txt")));

        String strict = WorkflowJson.write(def).replace("\"value\" : \"10\"", "\"value\" : \"2\"");
        Run review = engine.runAndWait(WorkflowJson.parse(strict).withId("strict"));
        assertEquals(RunStatus.SUCCEEDED, review.status(), String.valueOf(review.failure()));
        assertTrue(review.events().stream().anyMatch(e -> "branch 'needs_review' chosen".equals(e.message())));
        assertNull(review.variables().get("letters"), "no activity run without review");
        assertTrue(Files.exists(dir.resolve("out/proposal-for-review.json")));
    }
}
