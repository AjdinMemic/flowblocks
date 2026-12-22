package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.assist.WorkflowAdvisor;
import at.fhcampus.flowblocks.blocks.custom.CustomBlockService;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.Hint;
import at.fhcampus.flowblocks.definition.CustomBlockDefinition;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.InvalidDefinitionException;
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

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RulesAndCustomBlocksTest {

    @TempDir
    Path dir;

    private BlockRegistry registry;
    private WorkflowEngine engine;
    private InMemoryWorkflowRepository workflows;

    @BeforeEach
    void setUp() throws Exception {
        registry = TestSupport.registry();
        Clock fixed = Clock.fixed(LocalDate.of(2026, 12, 20).atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        engine = new WorkflowEngine(registry, EngineConfig.defaults().withWorkDir(dir).withClock(fixed));
        workflows = new InMemoryWorkflowRepository();
        Files.createDirectories(dir.resolve("examples"));
        Files.copy(Path.of("examples/open-items.csv"), dir.resolve("examples/open-items.csv"));
        Files.copy(Path.of("examples/registrations.csv"), dir.resolve("examples/registrations.csv"));
    }

    @AfterEach
    void tearDown() {
        engine.close();
    }

    private static Map<String, Object> rule(String name, String when, String then) {
        return Map.of("name", name, "when", when, "then", then);
    }

    private Run run(StepDefinition... steps) throws InterruptedException {
        return engine.runAndWait(WorkflowDefinition.of("wf", List.of(steps)));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Run run, String var) {
        return (List<Map<String, Object>>) run.variables().get(var);
    }

    private static StepDefinition readItems() {
        return step("read", "csv.read", "file", "examples/open-items.csv", "into", "items");
    }

    // ---------------------------------------------------------------- rules

    @Test
    void firstMatchStopsAtTheFirstApplicableRule() throws Exception {
        Run run = run(readItems(),
                step("days", "records.compute", "list", "items", "field", "days", "expression", "daysSince(dueDate)"),
                step("levels", "rules.apply", "list", "items", "mode", "first match", "rules", List.of(
                        rule("high", "days > 60", "level = 3"),
                        rule("mid", "days > 30", "level = 2"),
                        rule("rest", "true", "level = 0"))));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        Map<String, Object> moser = list(run, "items").get(4); // due 2026-09-30, 81 days
        assertEquals(0, BigDecimal.valueOf(3).compareTo((BigDecimal) moser.get("level")), "only the first matching rule applies");
        assertTrue(run.events().stream().anyMatch(e -> e.type() == RunEvent.Type.LOG && e.message().equals("rule 'mid' applied to 3 record(s)")));
    }

    @Test
    void allMatchesAppliesEveryApplicableRuleInOrder() throws Exception {
        Run run = run(readItems(),
                step("tags", "rules.apply", "list", "items", "mode", "all matches", "rules", List.of(
                        rule("base", "true", "tag = 'item'"),
                        rule("big", "amount >= 1000", "tag = tag + ',big'"))));
        assertEquals("item,big", list(run, "items").get(0).get("tag"));
        assertEquals("item", list(run, "items").get(1).get("tag"));
    }

    @Test
    void ruleErrorsNameRuleAndRecord() throws Exception {
        Run run = run(readItems(), step("bad", "rules.apply", "list", "items", "rules",
                List.of(rule("typo", "amout > 10", "x = 1"))));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("rule 1 'typo', record 1:"), run.failure().message());
        assertTrue(run.failure().message().contains("unknown field 'amout'"), run.failure().message());
    }

    @Test
    void validatorChecksRuleSyntaxBeforeRunning() {
        var errors = new DefinitionValidator(registry).validate(WorkflowDefinition.of("wf", List.of(
                step("r", "rules.apply", "rules", List.of(
                        rule("ok", "amount > 10", "level = 1"),
                        rule("broken", "amount >", "level = 1"),
                        rule("assign", "level = 1", "level 2"))),
                step("w", "records.where", "condition", "(level > 0"))));
        String all = errors.toString();
        assertTrue(all.contains("rule 2 'broken' when"), all);
        assertTrue(all.contains("use == to compare"), all);
        assertTrue(all.contains("rule 3 'assign' then"), all);
        assertTrue(all.contains("condition: at position"), all);
        assertEquals(4, errors.size(), all);
    }

    @Test
    void whereSplitsInsteadOfDropping() throws Exception {
        Run run = run(readItems(), step("big", "records.where", "list", "items", "condition", "amount >= 500", "restInto", "small"));
        assertEquals(4, list(run, "items").size());
        assertEquals(6, list(run, "small").size());
    }

    @Test
    void groupBuildsSumsMaxAndItems() throws Exception {
        Run run = run(readItems(), step("g", "records.group", "list", "items", "by", "partner", "carry", "name", "sum", "amount",
                "max", "amount", "into", "partners"));
        var partners = list(run, "partners");
        assertEquals(6, partners.size());
        var gruber = partners.get(1);
        assertEquals("Gruber & Söhne OG", gruber.get("name"));
        assertEquals(2, gruber.get("count"));
        assertEquals(0, new BigDecimal("499.90").compareTo((BigDecimal) gruber.get("amount_sum")));
        assertEquals(0, new BigDecimal("410.00").compareTo((BigDecimal) gruber.get("amount_max")));
        assertEquals(2, ((List<?>) gruber.get("items")).size());
    }

    // ---------------------------------------------------------------- dunning example

    @Test
    void dunningRunExampleProducesExpectedLetters() throws Exception {
        Run run = engine.runAndWait(WorkflowJson.read(Path.of("examples/dunning-run.json")));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));

        var dunnings = list(run, "dunnings");
        assertEquals(List.of("1001", "1002", "1003", "1005"), dunnings.stream().map(d -> d.get("partner")).toList());
        assertEquals(List.of(1, 2, 3, 2), dunnings.stream().map(d -> ((BigDecimal) d.get("level")).intValue()).toList());
        assertEquals(0, new BigDecimal("2465.00").compareTo((BigDecimal) dunnings.get(2).get("total")));

        var excluded = list(run, "notDunned").stream().map(i -> i.get("item")).toList();
        assertEquals(List.of("1000001", "1000007", "1000008", "1000010"), excluded);

        var sent = list(run, "sent");
        assertEquals("print", sent.get(2).get("channel"), "Moser has no e-mail address");
        assertEquals(1, run.events().stream().filter(e -> e.type() == RunEvent.Type.STEP_RETRY).count());

        String letter = Files.readString(dir.resolve("out/letters/1003_level3.txt"));
        assertTrue(letter.contains("LETZTE MAHNUNG"));
        assertTrue(letter.contains("2.465,00 EUR"));
        assertTrue(Files.exists(dir.resolve("out/not-dunned.json")));
    }

    @Test
    void lettersExplainMissingFields() throws Exception {
        Run run = run(readItems(), step("l", "dunning.letters", "list", "items"));
        assertEquals(RunStatus.FAILED, run.status());
        assertTrue(run.failure().message().contains("has no field 'level'"), run.failure().message());
    }

    @Test
    void dunningExampleHasNoAssistantWarnings() throws Exception {
        var advice = new WorkflowAdvisor(registry).advise(WorkflowJson.read(Path.of("examples/dunning-run.json")));
        assertEquals(List.of(), advice.hints().stream().filter(h -> h.severity() == Hint.Severity.WARNING).toList());
    }

    // ---------------------------------------------------------------- My Blocks

    private CustomBlockDefinition cleanEmails() throws Exception {
        return WorkflowJson.MAPPER.readValue(Path.of("examples/blocks/my.clean-emails.json").toFile(), CustomBlockDefinition.class);
    }

    @Test
    void customBlockRunsItsStepsWithParameters() throws Exception {
        new CustomBlockService(registry, workflows, null).define(cleanEmails());
        Run run = run(step("read", "csv.read", "file", "examples/registrations.csv", "into", "people"),
                step("clean", "my.clean-emails", "list", "people"));
        assertEquals(RunStatus.SUCCEEDED, run.status(), String.valueOf(run.failure()));
        assertEquals(4, list(run, "people").size());
        assertTrue(run.events().stream().anyMatch(e -> "clean/dedupe".equals(e.stepPath())), "inner steps are traceable by path");
    }

    @Test
    void customBlocksArePersistedAndReloaded() throws Exception {
        Path store = dir.resolve("blocks");
        new CustomBlockService(registry, workflows, store).define(cleanEmails());
        assertTrue(Files.exists(store.resolve("my.clean-emails.json")));

        BlockRegistry fresh = TestSupport.registry();
        var problems = new CustomBlockService(fresh, workflows, store).loadAll();
        assertEquals(List.of(), problems);
        assertTrue(fresh.find("my.clean-emails").isPresent());
    }

    @Test
    void customBlockValidation() throws Exception {
        var service = new CustomBlockService(registry, workflows, null);
        var undeclared = new CustomBlockDefinition("my.x", "x", null, List.of(),
                List.of(step("l", "log", "message", "${param:text}")));
        var e = assertThrows(InvalidDefinitionException.class, () -> service.define(undeclared));
        assertTrue(e.getMessage().contains("${param:text} is used"), e.getMessage());

        var badType = new CustomBlockDefinition("csv.read", "x", null, List.of(), List.of(step("l", "log", "message", "hi")));
        assertThrows(InvalidDefinitionException.class, () -> service.define(badType));

        var innerError = new CustomBlockDefinition("my.y", "y", null, List.of(), List.of(step("w", "wait", "ms", "soon")));
        var inner = assertThrows(InvalidDefinitionException.class, () -> service.define(innerError));
        assertTrue(inner.getMessage().contains("must be a number"), inner.getMessage());
    }

    @Test
    void customBlocksCannotContainThemselves() {
        var service = new CustomBlockService(registry, workflows, null);
        service.define(new CustomBlockDefinition("my.a", "a", null, List.of(), List.of(step("l", "log", "message", "a"))));
        service.define(new CustomBlockDefinition("my.b", "b", null, List.of(), List.of(step("a", "my.a"))));
        var cycle = new CustomBlockDefinition("my.a", "a", null, List.of(), List.of(step("b", "my.b")));
        var e = assertThrows(InvalidDefinitionException.class, () -> service.define(cycle));
        assertTrue(e.getMessage().contains("would contain itself"), e.getMessage());
    }

    @Test
    void usedCustomBlocksCannotBeDeleted() throws Exception {
        var service = new CustomBlockService(registry, workflows, null);
        service.define(cleanEmails());
        workflows.save(WorkflowDefinition.of("uses-it", List.of(step("c", "my.clean-emails"))));
        var e = assertThrows(IllegalStateException.class, () -> service.delete("my.clean-emails"));
        assertTrue(e.getMessage().contains("workflow uses-it"));
        workflows.delete("uses-it");
        service.delete("my.clean-emails");
        assertFalse(registry.find("my.clean-emails").isPresent());
    }

    @Test
    void builtInBlocksCannotBeReplaced() {
        assertThrows(IllegalArgumentException.class, () -> registry.replaceCustom(new TestSupport.RecordBlock()));
    }

    @Test
    void assistantFollowsDataFlowThroughCustomBlocks() throws Exception {
        new CustomBlockService(registry, workflows, null).define(new CustomBlockDefinition("my.load", "load {file}", null,
                List.of(new CustomBlockDefinition.Param("file", "a.csv", null)),
                List.of(step("r", "csv.read", "file", "${param:file}"))));
        var advice = new WorkflowAdvisor(registry).advise(WorkflowDefinition.of("wf", List.of(
                step("load", "my.load"), step("dedupe", "records.dedupe", "by", "email"))));
        assertFalse(advice.hints().stream().anyMatch(h -> h.message().contains("no block above creates it")), advice.hints().toString());
    }
}
