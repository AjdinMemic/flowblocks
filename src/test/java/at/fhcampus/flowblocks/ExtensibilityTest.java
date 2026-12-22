package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.ParamType;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.annotation.AnnotatedBlock;
import at.fhcampus.flowblocks.core.annotation.Execute;
import at.fhcampus.flowblocks.core.annotation.FlowBlock;
import at.fhcampus.flowblocks.core.annotation.Param;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.ErrorPolicy;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunEvent;
import at.fhcampus.flowblocks.engine.RunOptions;
import at.fhcampus.flowblocks.engine.RunStatus;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import at.fhcampus.flowblocks.observe.AuditLogObserver;
import at.fhcampus.flowblocks.observe.MetricsObserver;
import at.fhcampus.flowblocks.testkit.BlockContract;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import static at.fhcampus.flowblocks.TestSupport.record;
import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Challenge 3: plugins, annotations, interceptors (Decorator), I/O (Strategy), observers, execution policy. */
class ExtensibilityTest {

    @TempDir
    Path dir;

    private BlockRegistry registry;
    private WorkflowEngine engine;

    @BeforeEach
    void setUp() throws Exception {
        registry = TestSupport.registry();
        engine = new WorkflowEngine(registry, EngineConfig.defaults().withWorkDir(dir));
        Files.createDirectories(dir.resolve("examples"));
        for (String f : List.of("open-items.csv", "registrations.csv")) {
            Files.copy(Path.of("examples", f), dir.resolve("examples").resolve(f));
        }
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    private Run run(Object... steps) throws InterruptedException {
        List<at.fhcampus.flowblocks.definition.StepDefinition> list = new ArrayList<>();
        for (Object s : steps) list.add((at.fhcampus.flowblocks.definition.StepDefinition) s);
        return engine.runAndWait(WorkflowDefinition.of("wf", list));
    }

    // ---------------------------------------------------------------- annotations

    @FlowBlock(type = "test.greet", label = "greet {name} {times} times, {style}", category = "test",
            summary = "Greets someone.", tags = {"greet"}, sideEffects = false)
    static final class GreetBlock {
        enum Style { polite, casual }

        @Param(help = "who", required = true) String name;
        @Param(help = "how often") int times = 2;
        @Param(help = "tone") Style style = Style.polite;
        @Param(help = "result", role = ParamRole.WRITES) String into = "greeting";

        @Execute
        void run(StepContext ctx) {
            String word = style == Style.polite ? "Good day" : "Hi";
            ctx.set(into, (word + " " + name + "! ").repeat(times).trim());
        }
    }

    @Test
    void annotatedClassBecomesABlockWithDerivedParameters() {
        BlockSpec spec = AnnotatedBlock.of(GreetBlock.class).spec();
        assertEquals("test.greet", spec.type());
        ParamSpec times = spec.param("times").orElseThrow();
        assertEquals(ParamType.NUMBER, times.type());
        assertEquals(2, times.defaultValue());
        ParamSpec style = spec.param("style").orElseThrow();
        assertEquals(ParamType.CHOICE, style.type());
        assertEquals(List.of("polite", "casual"), style.choices());
        assertEquals("polite", style.defaultValue());
        assertTrue(spec.param("name").orElseThrow().required());
        assertEquals(ParamRole.WRITES, spec.param("into").orElseThrow().role());
        BlockContract.assertValid(AnnotatedBlock.of(GreetBlock.class));
    }

    @Test
    void annotatedBlockGetsFreshInstanceWithStepValues() throws Exception {
        registry.register(AnnotatedBlock.of(GreetBlock.class));
        Run run = run(step("g", "test.greet", "name", "Anna", "times", 2, "style", "casual"));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        assertEquals("Hi Anna! Hi Anna!", run.variables().get("greeting"));
        assertFalse(new DefinitionValidator(registry).validate(WorkflowDefinition.of("x",
                List.of(step("g", "test.greet")))).isEmpty(), "required name is checked before running");
    }

    @FlowBlock(type = "test.broken", label = "x", summary = "s")
    static final class NoExecute { }

    @Test
    void badAnnotationsFailFastWithClearMessages() {
        var e = assertThrows(IllegalArgumentException.class, () -> AnnotatedBlock.of(NoExecute.class));
        assertTrue(e.getMessage().contains("no @Execute method"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> AnnotatedBlock.of(String.class));
    }

    @Test
    void builtInAnnotatedBlocksWork() throws Exception {
        Run run = run(step("read", "csv.read", "file", "examples/open-items.csv", "into", "items"),
                step("sort", "records.sort", "list", "items", "by", "amount", "direction", "descending"),
                step("count", "records.count", "list", "items", "into", "n"));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        @SuppressWarnings("unchecked")
        var items = (List<Map<String, Object>>) run.variables().get("items");
        assertEquals("2300.00", items.get(0).get("amount"));
        assertEquals(10, run.variables().get("n"));
    }

    // ---------------------------------------------------------------- contract kit

    @Test
    void everyBuiltInBlockMeetsTheContract() {
        List<String> problems = new ArrayList<>();
        for (Block b : BlockRegistry.withDiscoveredPacks().all()) {
            BlockContract.check(b).forEach(p -> problems.add(b.type() + ": " + p));
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void contractReportsBrokenBlocks() {
        Block broken = new Block() {
            public BlockSpec spec() {
                return BlockSpec.of("Bad Type", "use {missing}", "x", "d",
                        ParamSpec.choice("mode", "z", List.of("a", "b"), "h"),
                        ParamSpec.number("n", false, null, "h").as(ParamRole.READS));
            }
            public void execute(StepContext ctx) { }
        };
        String problems = BlockContract.check(broken).toString();
        assertTrue(problems.contains("type 'Bad Type'"), problems);
        assertTrue(problems.contains("{missing}"), problems);
        assertTrue(problems.contains("not one of its choices"), problems);
        assertTrue(problems.contains("must be TEXT"), problems);
        assertTrue(problems.contains("no documentation"), problems);
        assertThrows(AssertionError.class, () -> BlockContract.assertValid(broken));
    }

    // ---------------------------------------------------------------- interceptors (Decorator)

    @Test
    void interceptorsWrapEveryStepInOrderAndCanShortCircuit() throws Exception {
        List<String> calls = new CopyOnWriteArrayList<>();
        registry.registerInterceptor(call -> {
            calls.add("outer>" + call.step().id());
            call.proceed();
            calls.add("outer<" + call.step().id());
        });
        registry.registerInterceptor(call -> {
            if (call.step().id().equals("blocked")) {
                call.context().log("blocked by policy");
                return; // do not proceed: the block is not executed
            }
            call.proceed();
        });
        Run run = run(record("a", "1"), record("blocked", "2"), record("c", "3"));
        assertEquals(List.of("1", "3"), run.variables().get("trace"));
        assertEquals(List.of("outer>a", "outer<a", "outer>blocked", "outer<blocked", "outer>c", "outer<c"), calls);
    }

    @Test
    void dryRunComputesEverythingButChangesNothing() throws Exception {
        Run run = engine.runAndWait(WorkflowJson.read(Path.of("examples/dunning-run.json")), RunOptions.dry());
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        assertTrue(run.dryRun());
        assertEquals(4, ((List<?>) run.variables().get("dunnings")).size(), "proposal is computed");
        assertFalse(Files.exists(dir.resolve("out")), "no file written");
        assertTrue(run.events().stream().anyMatch(e -> e.message() != null && e.message().startsWith("dry run: skipped, 'emit'")));
    }

    // ---------------------------------------------------------------- execution policy

    @Test
    void timeoutFailsCooperativeAndBlockingSteps() throws Exception {
        Run cooperative = run(step("w", "wait", "ms", 5000).withTimeout(100));
        assertEquals(RunStatus.FAILED, cooperative.status());
        assertEquals("StepTimeoutException", cooperative.failure().errorType());

        registry.register(new Block() {
            public BlockSpec spec() { return BlockSpec.of("test.block", "block", "test", "d"); }
            public void execute(StepContext ctx) throws Exception { Thread.sleep(5000); } // ignores the context
        });
        long t0 = System.currentTimeMillis();
        Run blocking = run(step("b", "test.block").withTimeout(150).withOnError(ErrorPolicy.retry(1, 0, null)));
        assertEquals(RunStatus.FAILED, blocking.status());
        assertEquals(2, blocking.failure().attempts(), "timeout counts as failure, so RETRY applies");
        assertTrue(System.currentTimeMillis() - t0 < 3000, "watchdog interrupts the blocking call");
        Run after = run(record("next", "ok"));
        assertEquals(RunStatus.SUCCEEDED, after.status(), "the worker thread is clean again");
    }

    @Test
    void timeoutRulesAreValidated() {
        String errors = new DefinitionValidator(registry).validate(WorkflowDefinition.of("wf", List.of(
                record("a", "1").withTimeout(0),
                step("loop", "repeat", "times", 2).withChildren(List.of(record("b", "2"))).withTimeout(100)))).toString();
        assertTrue(errors.contains("timeoutMs must be greater than 0"), errors);
        assertTrue(errors.contains("not on containers"), errors);
    }

    // ---------------------------------------------------------------- I/O plane (Strategy)

    @Test
    void sourcesAndSinksAreChosenByScheme() throws Exception {
        Run run = run(
                step("r", "data.read", "source", "csv:examples/open-items.csv", "into", "items"),
                step("w1", "data.write", "list", "items", "target", "json:out/items.json"),
                step("w2", "data.write", "list", "items", "target", "memory:items"),
                step("r2", "data.read", "source", "out/items.json", "into", "fromJson"),
                step("r3", "data.read", "source", "memory:items", "into", "fromMemory"),
                step("w3", "data.write", "list", "fromMemory", "target", "csv:out/items.csv?delimiter=;"),
                step("r4", "data.read", "source", "csv:out/items.csv?delimiter=;", "into", "back"));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        for (String v : List.of("fromJson", "fromMemory", "back")) {
            assertEquals(run.variables().get("items"), run.variables().get(v), v + " equals the original");
        }
        assertTrue(Files.readString(dir.resolve("out/items.csv")).contains("Gruber & Söhne OG;"));
    }

    @Test
    void unknownSchemesAndFormatsExplainTheOptions() throws Exception {
        Run run = run(step("r", "data.read", "source", "ftp:server/file", "into", "x"));
        assertTrue(run.failure().message().contains("no data source for 'ftp:'"), run.failure().message());
        assertTrue(run.failure().message().contains("csv"), run.failure().message());
        Run noExt = run(step("r", "data.read", "source", "data/file", "into", "x"));
        assertTrue(noExt.failure().message().contains("cannot tell the format"), noExt.failure().message());
    }

    @Test
    void anotherTeamCanAddASchemeWithoutTouchingBlocks() throws Exception {
        registry.registerSource(new at.fhcampus.flowblocks.core.DataSource() {
            public String scheme() { return "demo"; }
            public List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) {
                return List.of(Map.of("name", location, "n", options.getOrDefault("n", "1")));
            }
        });
        Run run = run(step("r", "data.read", "source", "demo:hello?n=3", "into", "x"));
        assertEquals(List.of(Map.of("name", "hello", "n", "3")), run.variables().get("x"));
    }

    // ---------------------------------------------------------------- observability (Observer)

    @Test
    void auditObserverRecordsOnlySelectedEvents() throws Exception {
        Path audit = dir.resolve("audit/audit.jsonl");
        registry.registerObserver(new AuditLogObserver(audit, Set.of(RunEvent.Type.RUN_STARTED, RunEvent.Type.STEP_FAILED)));
        run(record("a", "1"), step("boom", "fail", "message", "disk full"));
        List<String> lines = Files.readAllLines(audit);
        assertEquals(2, lines.size(), lines.toString());
        assertTrue(lines.get(1).contains("\"step\":\"boom\"") && lines.get(1).contains("disk full"), lines.get(1));
    }

    @Test
    void metricsAndBrokenObserversDoNotAffectRuns() throws Exception {
        MetricsObserver metrics = new MetricsObserver();
        registry.registerObserver(metrics);
        registry.registerObserver((w, r, e) -> { throw new IllegalStateException("observer bug"); });
        Run run = run(record("a", "1"), step("flaky", "fail", "attempts", 1).withOnError(ErrorPolicy.retry(2, 0, null)));
        assertEquals(RunStatus.SUCCEEDED, run.status(), "a failing observer never changes the run");
        @SuppressWarnings("unchecked")
        var blocks = (Map<String, Map<String, Object>>) metrics.snapshot().get("blocks");
        assertEquals(1L, blocks.get("fail").get("retries"));
        assertEquals(1L, ((Map<?, ?>) metrics.snapshot().get("runs")).get("succeeded"));
    }

    @Test
    void runKeepsADataPreviewPerStep() throws Exception {
        Run run = run(step("read", "csv.read", "file", "examples/open-items.csv", "into", "items"),
                step("big", "records.where", "list", "items", "condition", "amount >= 500", "restInto", "small"));
        var preview = run.previews().get("big");
        assertEquals(4, ((Map<?, ?>) preview.get("items")).get("count"));
        assertEquals(6, ((Map<?, ?>) preview.get("small")).get("count"));
        assertEquals(10, ((List<?>) ((Map<?, ?>) run.previews().get("read").get("items")).get("rows")).size());
    }
}
