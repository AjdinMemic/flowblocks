package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.api.FlowServer;
import at.fhcampus.flowblocks.assist.WorkflowAdvisor;
import at.fhcampus.flowblocks.blocks.custom.CustomBlockService;
import at.fhcampus.flowblocks.coordination.TriggerService;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.Hint;
import at.fhcampus.flowblocks.definition.CustomBlockDefinition;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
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

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every demo in examples/ runs and produces the results described in docs/DEMOS.md. */
class DemosTest {

    @TempDir
    Path dir;

    private BlockRegistry registry;
    private WorkflowEngine engine;
    private InMemoryWorkflowRepository workflows;
    private TriggerService triggers;

    @BeforeEach
    void setUp() throws Exception {
        registry = TestSupport.registry();
        engine = new WorkflowEngine(registry, EngineConfig.defaults().withWorkDir(dir));
        workflows = new InMemoryWorkflowRepository();
        triggers = new TriggerService(engine, workflows);
        new CustomBlockService(registry, workflows, null).define(WorkflowJson.MAPPER.readValue(
                Path.of("examples/blocks/my.clean-emails.json").toFile(), CustomBlockDefinition.class));
        Files.createDirectories(dir.resolve("examples"));
        try (Stream<Path> csv = Files.list(Path.of("examples"))) {
            for (Path f : csv.filter(p -> p.toString().endsWith(".csv")).toList()) {
                Files.copy(f, dir.resolve("examples").resolve(f.getFileName()));
            }
        }
        // saved workflows, so that event triggers find the second workflows
        try (Stream<Path> json = Files.list(Path.of("examples"))) {
            for (Path f : json.filter(p -> p.getFileName().toString().startsWith("demo-")).toList()) {
                workflows.save(WorkflowJson.read(f));
            }
        }
    }

    @AfterEach
    void tearDown() {
        triggers.close();
        engine.close();
    }

    private Run run(String id) throws Exception {
        Run run = engine.runAndWait(workflows.find(id).orElseThrow());
        assertEquals(RunStatus.SUCCEEDED, run.status(), id + ": " + run.failure());
        return run;
    }

    private Run awaitTriggered(String workflowId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            for (var s : engine.recentRuns(50)) {
                if (s.workflowId().equals(workflowId) && s.status().terminal()) return engine.run(s.id()).orElseThrow();
            }
            Thread.sleep(20);
        }
        throw new AssertionError(workflowId + " was not started by its trigger");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Run run, String var) {
        return (List<Map<String, Object>>) run.variables().get(var);
    }

    private static BigDecimal dec(Object v) {
        return new BigDecimal(String.valueOf(v));
    }

    @Test
    void allDemosAreValidAndTheAssistantHasNoWarnings() {
        var validator = new DefinitionValidator(registry);
        var advisor = new WorkflowAdvisor(registry);
        List<String> problems = new ArrayList<>();
        for (WorkflowDefinition def : workflows.findAll()) {
            validator.validate(def).forEach(e -> problems.add(def.id() + ": " + e));
            advisor.advise(def).hints().stream().filter(h -> h.severity() == Hint.Severity.WARNING)
                    .forEach(h -> problems.add(def.id() + ": " + h.message()));
        }
        assertEquals(List.of(), problems);
        assertEquals(8, workflows.findAll().size());
    }

    @Test
    void demo1ExpensesApprovesPaysAndTriggersPayout() throws Exception {
        Run run = run("demo-1-expenses");
        var payouts = list(run, "payouts");
        assertEquals(List.of("Anna Huber", "Ben Gruber", "Clara Wagner"), payouts.stream().map(p -> p.get("employee")).toList());
        assertEquals(0, dec("89.90").compareTo(dec(payouts.get(0).get("amount_sum"))));
        assertEquals(List.of("R2", "R3", "R7"), list(run, "open").stream().map(r -> r.get("id")).toList());
        assertEquals("R5", list(run, "invalid").get(0).get("id"));
        assertTrue(Files.readString(dir.resolve("out/expenses/needs-review.csv")).contains("over 500 EUR"));

        Run payout = awaitTriggered("demo-1b-payout");
        assertEquals(RunStatus.SUCCEEDED, payout.status(), String.valueOf(payout.failure()));
        assertEquals("event expenses.approved", payout.startedBy());
        assertTrue(Files.readString(dir.resolve("out/expenses/payment-orders.json")).contains("TRAVEL-ANNA HUBER"));
    }

    @Test
    void demo2CoursesUsesMyBlockAndDetectsOverbooking() throws Exception {
        Run run = run("demo-2-courses");
        assertEquals(7, list(run, "records").size());
        assertEquals(2, list(run, "waitlist").size());
        assertEquals("Anna Huber", list(run, "records").get(0).get("name"), "sorted by name");
        assertTrue(run.events().stream().anyMatch(e -> "branch 'overbooked' chosen".equals(e.message())));
        assertTrue(run.events().stream().anyMatch(e -> "clean/dedupe".equals(e.stepPath())), "My Block steps are traceable");
    }

    @Test
    void demo3StockCreatesOrdersPerSupplier() throws Exception {
        Run run = run("demo-3-stock");
        var items = list(run, "items");
        assertEquals("1 critical", items.get(0).get("urgency"));
        var orders = list(run, "orders");
        assertEquals(3, orders.size());
        var coffee = orders.stream().filter(o -> "CoffeeCo".equals(o.get("supplier"))).findFirst().orElseThrow();
        assertEquals(0, dec("201.60").compareTo(dec(coffee.get("orderValue_sum"))), "12 x 16.80");
        assertTrue(workflows.find("demo-3-stock").orElseThrow().triggers().get(0).every().equals("2m"));
    }

    @Test
    void demo4GradesMapsToTheAustrianScale() throws Exception {
        Run run = run("demo-4-grades");
        assertEquals(8, list(run, "records").size());
        assertEquals(List.of("Clara Wagner", "Hannes Berger"),
                list(run, "failed").stream().map(r -> r.get("student")).sorted().toList());
        assertEquals("Gina Steiner", list(run, "records").get(0).get("student"), "best first");
        assertEquals(5, list(run, "distribution").size());
    }

    @Test
    void demo5ResilienceRetriesSkipsAndCompensates() throws Exception {
        Run normal = run("demo-5-resilience");
        assertEquals(2, normal.events().stream().filter(e -> e.type() == RunEvent.Type.STEP_RETRY).count());
        assertEquals(List.of("optional_statistics", "slow_report"), normal.warnings().stream().map(w -> w.stepId()).toList());
        assertTrue(Files.exists(dir.resolve("out/resilience/report.json")));

        String outage = WorkflowJson.write(workflows.find("demo-5-resilience").orElseThrow())
                .replace("\"value\" : \"no\"", "\"value\" : \"yes\"");
        Run failed = engine.runAndWait(WorkflowJson.parse(outage));
        assertEquals(RunStatus.FAILED, failed.status());
        assertTrue(failed.compensated());
        assertFalse(Files.exists(dir.resolve("out/resilience/report.json")), "report deleted again");
    }

    @Test
    void demo6FormatsRoundTripAndHandOverThroughMemory() throws Exception {
        Run run = run("demo-6-formats");
        assertEquals(10, run.variables().get("n"));
        assertTrue(Files.readString(dir.resolve("out/formats/items-excel.csv")).startsWith("item;partner;name"));
        Run totals = awaitTriggered("demo-6b-totals");
        assertEquals(RunStatus.SUCCEEDED, totals.status(), String.valueOf(totals.failure()));
        assertEquals(6, list(totals, "totals").size());
        assertEquals("Moser Handels KG", list(totals, "totals").get(0).get("name"), "largest total first");
    }

    @Test
    void resultFilesCanBeListedAndViewedButNotOutsideOut() throws Exception {
        run("demo-4-grades");
        Files.writeString(dir.resolve("secret.txt"), "not for the browser");
        try (FlowServer server = new FlowServer(engine, workflows, 0)) {
            server.start();
            HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
            String base = "http://127.0.0.1:" + server.port();
            String list = http.send(HttpRequest.newBuilder(URI.create(base + "/files")).build(),
                    HttpResponse.BodyHandlers.ofString()).body();
            assertTrue(list.contains("out/grades/distribution.json"), list);
            var content = http.send(HttpRequest.newBuilder(URI.create(base + "/files/content?path=out/grades/retake.csv")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, content.statusCode());
            assertTrue(content.body().contains("Clara Wagner"));
            var escape = http.send(HttpRequest.newBuilder(URI.create(base + "/files/content?path=out/../secret.txt")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, escape.statusCode());
        }
    }
}
