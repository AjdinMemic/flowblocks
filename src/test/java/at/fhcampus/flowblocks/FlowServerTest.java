package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.api.FlowServer;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import at.fhcampus.flowblocks.store.InMemoryWorkflowRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlowServerTest {

    private WorkflowEngine engine;
    private FlowServer server;
    private final HttpClient http = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

    @BeforeEach
    void setUp() throws Exception {
        engine = new WorkflowEngine(TestSupport.registry(), EngineConfig.defaults());
        server = new FlowServer(engine, new InMemoryWorkflowRepository(), 0);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.close();
        engine.close();
    }

    private record Response(int status, JsonNode json) { }

    private Response call(String method, String path, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "application/json").build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        JsonNode json = res.body().isEmpty() ? null : WorkflowJson.MAPPER.readTree(res.body());
        return new Response(res.statusCode(), json);
    }

    private JsonNode awaitTerminal(String runId) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            JsonNode run = call("GET", "/runs/" + runId, null).json();
            String s = run.get("status").asText();
            if (s.equals("SUCCEEDED") || s.equals("FAILED") || s.equals("CANCELLED")) {
                return run;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("run did not finish");
    }

    @Test
    void blocksEndpointListsPalette() throws Exception {
        Response r = call("GET", "/blocks", null);
        assertEquals(200, r.status());
        assertTrue(r.json().toString().contains("\"type\":\"csv.read\""));
    }

    @Test
    void putSavesValidWorkflowAndRunsIt() throws Exception {
        String def = """
                {"name":"demo","steps":[
                  {"id":"a","type":"var.set","params":{"name":"x","value":"41"}},
                  {"id":"b","type":"var.change","params":{"name":"x","by":1}}]}""";
        assertEquals(200, call("PUT", "/workflows/demo", def).status());
        assertEquals("demo", call("GET", "/workflows/demo", null).json().get("id").asText());

        Response started = call("POST", "/workflows/demo/runs", null);
        assertEquals(202, started.status());
        JsonNode run = awaitTerminal(started.json().get("id").asText());
        assertEquals("SUCCEEDED", run.get("status").asText());
        assertEquals("42", run.get("variables").get("x").asText());
    }

    @Test
    void putRejectsInvalidWorkflowWithErrorList() throws Exception {
        Response r = call("PUT", "/workflows/bad", "{\"steps\":[{\"id\":\"x\",\"type\":\"nope\"}]}");
        assertEquals(400, r.status());
        assertEquals("x", r.json().get("errors").get(0).get("path").asText());
    }

    @Test
    void putRejectsMismatchingIdAndUnsafeIds() throws Exception {
        assertEquals(400, call("PUT", "/workflows/a", "{\"id\":\"b\",\"steps\":[]}").status());
        assertEquals(400, call("PUT", "/workflows/my.workflow", "{\"steps\":[]}").status());
        assertEquals(404, call("PUT", "/workflows/..%2Fetc", "{\"steps\":[]}").status());
    }

    @Test
    void runCanBeCancelledViaApi() throws Exception {
        call("PUT", "/workflows/slow", "{\"steps\":[{\"id\":\"w\",\"type\":\"wait\",\"params\":{\"ms\":10000}}]}");
        String runId = call("POST", "/workflows/slow/runs", null).json().get("id").asText();
        Thread.sleep(100);
        assertEquals(202, call("POST", "/runs/" + runId + "/cancel", null).status());
        assertEquals("CANCELLED", awaitTerminal(runId).get("status").asText());
        assertEquals(409, call("POST", "/runs/" + runId + "/cancel", null).status());
    }

    @Test
    void unknownResourcesReturn404() throws Exception {
        assertEquals(404, call("GET", "/workflows/missing", null).status());
        assertEquals(404, call("GET", "/runs/missing", null).status());
        assertEquals(404, call("POST", "/workflows/missing/runs", null).status());
    }

    @Test
    void assistantEndpointsWork() throws Exception {
        Response search = call("GET", "/assist/search?q=remove%20double%20emails", null);
        assertEquals(200, search.status());
        assertEquals("records.dedupe", search.json().get(0).get("type").asText());

        Response check = call("POST", "/assist/check",
                "{\"id\":\"x\",\"steps\":[{\"id\":\"d\",\"type\":\"records.dedupe\",\"params\":{\"by\":\"email\"}}]}");
        assertEquals(200, check.status());
        assertTrue(check.json().get("advice").get("hints").size() > 0);
        assertEquals(0, check.json().get("validation").size());

        Response explain = call("POST", "/assist/explain",
                "{\"stepPath\":\"r\",\"stepId\":\"r\",\"blockType\":\"csv.read\",\"errorType\":\"NoSuchFileException\",\"message\":\"a.csv\",\"attempts\":1}");
        assertEquals("File not found", explain.json().get("title").asText());
    }

    @Test
    void customBlockEndpoints() throws Exception {
        String def = """
                {"label":"say {text}","params":[{"name":"text","defaultValue":"hi"}],
                 "steps":[{"id":"l","type":"log","params":{"message":"${param:text}"}}]}""";
        assertEquals(200, call("PUT", "/custom-blocks/my.say", def).status());
        assertTrue(call("GET", "/blocks", null).json().toString().contains("\"type\":\"my.say\""));
        assertEquals(400, call("PUT", "/custom-blocks/bad-id", def).status());
        call("PUT", "/workflows/greet", "{\"steps\":[{\"id\":\"s\",\"type\":\"my.say\"}]}");
        assertEquals(409, call("DELETE", "/custom-blocks/my.say", null).status());
        call("DELETE", "/workflows/greet", null);
        assertEquals(204, call("DELETE", "/custom-blocks/my.say", null).status());
    }

    @Test
    void dryRunEventsRunsMetricsAndPluginsEndpoints() throws Exception {
        call("PUT", "/workflows/writer", "{\"steps\":[{\"id\":\"s\",\"type\":\"var.set\",\"params\":{\"name\":\"x\",\"value\":\"1\"}},"
                + "{\"id\":\"w\",\"type\":\"data.write\",\"params\":{\"list\":\"x\",\"target\":\"memory:x\"}}]}");
        String dry = call("POST", "/workflows/writer/runs?dryRun=true", null).json().get("id").asText();
        JsonNode run = awaitTerminal(dry);
        assertTrue(run.get("dryRun").asBoolean());
        assertTrue(run.toString().contains("dry run: skipped"));

        call("PUT", "/workflows/listener", "{\"triggers\":[{\"on\":\"hello\"}],\"steps\":[{\"id\":\"l\",\"type\":\"log\",\"params\":{\"message\":\"got ${var:who}\"}}]}");
        Response published = call("POST", "/events/hello", "{\"who\":\"Anna\"}");
        assertEquals(202, published.status());
        assertEquals(1, published.json().get("startedRuns").size());
        String triggered = published.json().get("startedRuns").get(0).asText().split(":")[1];
        assertTrue(awaitTerminal(triggered).toString().contains("got Anna"));

        assertTrue(call("GET", "/runs", null).json().size() >= 2);
        assertEquals("hello", call("GET", "/events", null).json().get(0).get("event").get("name").asText());
        assertTrue(call("GET", "/metrics", null).json().get("runs").get("succeeded").asInt() >= 1);
        assertTrue(call("GET", "/plugins", null).json().get("sources").toString().contains("memory"));
    }

    @Test
    void uiIsServed() throws Exception {
        HttpResponse<String> res = http.send(HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + server.port() + "/")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, res.statusCode());
        assertTrue(res.body().contains("FlowBlocks"));
    }
}
