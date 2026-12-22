package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.assist.BlockFinder;
import at.fhcampus.flowblocks.assist.FailureExplainer;
import at.fhcampus.flowblocks.assist.WorkflowAdvisor;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.Hint;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.StepFailure;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static at.fhcampus.flowblocks.TestSupport.step;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssistantTest {

    private final BlockFinder finder = new BlockFinder(TestSupport.registry());
    private final WorkflowAdvisor advisor = new WorkflowAdvisor(TestSupport.registry());
    private final FailureExplainer explainer = new FailureExplainer();

    private String top(String query) {
        var results = finder.search(query, 5);
        assertFalse(results.isEmpty(), "no result for: " + query);
        return results.get(0).type();
    }

    // ---------------------------------------------------------------- finder

    @Test
    void findsBlocksFromPlainLanguageGoals() {
        assertEquals("records.dedupe", top("remove double emails"));
        assertEquals("repeat", top("do something 5 times"));
        assertEquals("json.write", top("save the result as json"));
        assertEquals("csv.read", top("load a csv file"));
        assertEquals("records.normalize", top("make emails lowercase"));
        assertEquals("wait", top("pause for a second"));
        assertEquals("if", top("only when there are rejected records"));
    }

    @Test
    void finderExplainsWhichWordsMatched() {
        var match = finder.search("remove duplicates", 1).get(0);
        assertTrue(match.matched().contains("duplicate"), match.matched().toString());
        assertNotNull(match.summary());
        assertNotNull(match.example());
    }

    @Test
    void finderReturnsNothingForEmptyOrUnknownQueries() {
        assertTrue(finder.search("", 5).isEmpty());
        assertTrue(finder.search("the a to", 5).isEmpty());
        assertTrue(finder.search("xylophone", 5).isEmpty());
    }

    @Test
    void synonymsAndPluralsAreNormalized() {
        assertEquals("duplicate", BlockFinder.canonical("dupes"));
        assertEquals("repeat", BlockFinder.canonical("loops"));
        assertEquals("record", BlockFinder.canonical("records"));
    }

    // ---------------------------------------------------------------- advisor

    private static boolean has(List<Hint> hints, String stepId, String fragment) {
        return hints.stream().anyMatch(h -> java.util.Objects.equals(h.stepId(), stepId) && h.message().contains(fragment));
    }

    @Test
    void exampleWorkflowsGetNoWarnings() throws Exception {
        for (String file : List.of("examples/clean-registrations.json", "examples/retry-demo.json")) {
            var advice = advisor.advise(WorkflowJson.read(Path.of(file)));
            var warnings = advice.hints().stream().filter(h -> h.severity() == Hint.Severity.WARNING).toList();
            assertEquals(List.of(), warnings, file);
        }
    }

    @Test
    void warnsWhenDataIsUsedBeforeItIsCreated() {
        var advice = advisor.advise(WorkflowDefinition.of("wf", List.of(step("dedupe", "records.dedupe", "by", "email"))));
        Hint hint = advice.hints().stream().filter(h -> "dedupe".equals(h.stepId())
                && h.message().contains("no block above creates it")).findFirst().orElseThrow();
        assertEquals(Hint.Severity.WARNING, hint.severity());
        assertEquals("csv.read", hint.suggestedBlock(), "suggests the block that creates 'records'");
    }

    @Test
    void warnsAboutUnsetPlaceholderVariables() {
        var advice = advisor.advise(WorkflowDefinition.of("wf", List.of(step("say", "log", "message", "total ${var:total}"))));
        assertTrue(has(advice.hints(), "say", "${var:total}"), advice.hints().toString());
    }

    @Test
    void loopCounterIsVisibleInsideTheLoop() {
        var loop = step("loop", "repeat", "times", 2).withChildren(List.of(step("say", "log", "message", "round ${var:i}")));
        var advice = advisor.advise(WorkflowDefinition.of("wf", List.of(loop)));
        assertFalse(has(advice.hints(), "say", "not set"), advice.hints().toString());
    }

    @Test
    void reportsUnusedResultsAndEmptyContainers() {
        var advice = advisor.advise(WorkflowDefinition.of("wf", List.of(
                step("read", "csv.read", "file", "a.csv"),
                step("check", "records.validate", "required", "name"),
                step("when", "if", "variable", "records"),
                step("save", "json.write", "file", "out.json"))));
        assertTrue(has(advice.hints(), "check", "'rejected' is created here but no later block uses it"), advice.hints().toString());
        assertTrue(has(advice.hints(), "when", "no blocks inside"), advice.hints().toString());
    }

    @Test
    void dataPackRuleWarnsAboutDedupeWithoutNormalize() {
        var advice = advisor.advise(WorkflowDefinition.of("wf", List.of(
                step("read", "csv.read", "file", "a.csv"),
                step("dedupe", "records.dedupe", "by", "email"),
                step("save", "json.write", "file", "out.json"))));
        Hint hint = advice.hints().stream().filter(h -> h.message().contains("compared exactly")).findFirst().orElseThrow();
        assertEquals("records.normalize", hint.suggestedBlock());
    }

    @Test
    void dataPackRuleNoticesThatNothingIsSaved() {
        var advice = advisor.advise(WorkflowDefinition.of("wf", List.of(step("read", "csv.read", "file", "a.csv"))));
        assertTrue(advice.hints().stream().anyMatch(h -> "json.write".equals(h.suggestedBlock())), advice.hints().toString());
    }

    @Test
    void suggestsNextBlocks() {
        assertTrue(advisor.advise(WorkflowDefinition.of("wf", List.of())).next().contains("csv.read"),
                "empty workflow suggests a block that loads data");
        var afterRead = advisor.advise(WorkflowDefinition.of("wf", List.of(step("read", "csv.read", "file", "a.csv")))).next();
        assertTrue(afterRead.contains("records.normalize") && afterRead.contains("records.validate"), afterRead.toString());
    }

    @Test
    void blockPacksCanContributeTheirOwnRules() {
        var registry = TestSupport.registry().registerRule((def, reg) ->
                List.of(Hint.info(null, "custom rule ran for " + def.id(), null)));
        var advice = new WorkflowAdvisor(registry).advise(WorkflowDefinition.of("mine", List.of()));
        assertTrue(has(advice.hints(), null, "custom rule ran for mine"));
    }

    @Test
    void everyBuiltInBlockIsDocumented() {
        for (BlockSpec spec : TestSupport.registry().specs()) {
            if (spec.category().equals("test")) {
                continue;
            }
            assertNotNull(spec.doc(), spec.type() + " has no doc");
            assertFalse(spec.doc().summary().isBlank(), spec.type());
            assertFalse(spec.doc().tags().isEmpty(), spec.type());
        }
        assertEquals(ParamRole.WRITES, TestSupport.registry().require("csv.read").spec().param("into").orElseThrow().role());
    }

    // ---------------------------------------------------------------- explainer

    @Test
    void explainsCommonFailuresInPlainWords() {
        assertEquals("File not found", explainer.explain(
                new StepFailure("read", "read", "csv.read", "NoSuchFileException", "nope.csv: CSV file not found", 1)).title());
        assertEquals("Missing data", explainer.explain(
                new StepFailure("d", "d", "records.dedupe", "IllegalStateException",
                        "variable 'records' does not exist - did a previous step produce it?", 1)).title());
        var retried = explainer.explain(new StepFailure("x", "x", "http.get", "IOException", "timeout", 3));
        assertTrue(retried.text().contains("tried 3 times"), retried.text());
    }
}
