package at.fhcampus.flowblocks.api;

import at.fhcampus.flowblocks.assist.BlockFinder;
import at.fhcampus.flowblocks.assist.FailureExplainer;
import at.fhcampus.flowblocks.assist.WorkflowAdvisor;
import at.fhcampus.flowblocks.blocks.custom.CustomBlockService;
import at.fhcampus.flowblocks.definition.CustomBlockDefinition;
import at.fhcampus.flowblocks.definition.InvalidDefinitionException;
import at.fhcampus.flowblocks.definition.ValidationError;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.StepFailure;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import at.fhcampus.flowblocks.store.FileWorkflowRepository;
import at.fhcampus.flowblocks.store.WorkflowRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

/**
 * Control API + block editor UI, built on the JDK's HttpServer (no framework needed).
 *
 * <pre>
 * GET    /                      block editor (UI)
 * GET    /blocks                palette: specs of all registered blocks
 * GET    /workflows             list of saved workflows
 * GET    /workflows/{id}        definition
 * PUT    /workflows/{id}        validate + save definition
 * DELETE /workflows/{id}
 * POST   /workflows/{id}/runs   start a run of a saved workflow
 * POST   /validate              validate a definition without saving
 * GET    /runs/{id}             status, events, errors
 * POST   /runs/{id}/cancel      send cancellation signal
 * POST   /workflows/{id}/runs?dryRun=true   dry run: compute everything, skip side effects
 * GET    /runs                  recent runs (also those started by events and schedules)
 * GET    /events                recent events and the runs they started
 * POST   /events/{name}         publish an event (body: JSON object = payload)
 * GET    /files                 result files below out/ (newest first)
 * GET    /files/content?path=out/..[&amp;download=1]   one result file
 * GET    /metrics               run and block statistics
 * GET    /plugins               registered plugins, data schemes, interceptors, observers
 * GET    /custom-blocks         My Blocks (user-defined blocks)
 * PUT    /custom-blocks/{type}  create or replace a My Block
 * DELETE /custom-blocks/{type}  delete (409 while it is used)
 * GET    /assist/search?q=...   find blocks for a goal in plain words
 * POST   /assist/check          hints + suggested next blocks for a definition
 * POST   /assist/explain        plain explanation of a step failure
 * </pre>
 */
public final class FlowServer implements AutoCloseable {

    private static final ObjectMapper JSON = WorkflowJson.MAPPER;

    private final WorkflowEngine engine;
    private final WorkflowRepository repository;
    private final HttpServer server;
    private final BlockFinder finder;
    private final WorkflowAdvisor advisor;
    private final FailureExplainer explainer = new FailureExplainer();
    private final CustomBlockService customBlocks;
    private final at.fhcampus.flowblocks.coordination.TriggerService triggers;
    private final at.fhcampus.flowblocks.observe.MetricsObserver metrics = new at.fhcampus.flowblocks.observe.MetricsObserver();

    public FlowServer(WorkflowEngine engine, WorkflowRepository repository, int port) throws IOException {
        this(engine, repository, new CustomBlockService(engine.registry(), repository, null), port);
    }

    public FlowServer(WorkflowEngine engine, WorkflowRepository repository, CustomBlockService customBlocks, int port)
            throws IOException {
        this(engine, repository, customBlocks, new at.fhcampus.flowblocks.coordination.TriggerService(engine, repository), port);
    }

    public FlowServer(WorkflowEngine engine, WorkflowRepository repository, CustomBlockService customBlocks,
                      at.fhcampus.flowblocks.coordination.TriggerService triggers, int port) throws IOException {
        this.engine = engine;
        this.customBlocks = customBlocks;
        this.triggers = triggers;
        engine.registry().registerObserver(metrics);
        this.repository = repository;
        this.finder = new BlockFinder(engine.registry());
        this.advisor = new WorkflowAdvisor(engine.registry());
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        this.server.setExecutor(Executors.newFixedThreadPool(4));
        this.server.createContext("/", this::handle);
    }

    public void start() {
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    // ------------------------------------------------------------------ routing

    private void handle(HttpExchange ex) throws IOException {
        try {
            String method = ex.getRequestMethod();
            String[] p = ex.getRequestURI().getPath().replaceAll("^/+|/+$", "").split("/");
            String first = p[0];

            if (method.equals("GET") && (first.isEmpty() || first.equals("index.html"))) {
                serveUi(ex);
            } else if (first.equals("blocks") && p.length == 1 && method.equals("GET")) {
                send(ex, 200, engine.registry().specs());
            } else if (first.equals("validate") && p.length == 1 && method.equals("POST")) {
                WorkflowDefinition def = WorkflowJson.parse(body(ex));
                List<ValidationError> errors = engine.validator().validate(def);
                send(ex, 200, Map.of("valid", errors.isEmpty(), "errors", errors));
            } else if (first.equals("custom-blocks")) {
                customBlocks(ex, method, p);
            } else if (first.equals("assist") && p.length == 2) {
                assist(ex, method, p[1]);
            } else if (first.equals("workflows")) {
                workflows(ex, method, p);
            } else if (first.equals("runs") && p.length == 1 && method.equals("GET")) {
                send(ex, 200, engine.recentRuns(30));
            } else if (first.equals("events")) {
                events(ex, method, p);
            } else if (first.equals("files") && method.equals("GET")) {
                files(ex, p);
            } else if (first.equals("metrics") && method.equals("GET")) {
                send(ex, 200, metrics.snapshot());
            } else if (first.equals("plugins") && method.equals("GET")) {
                var r = engine.registry();
                send(ex, 200, Map.of("plugins", r.plugins(), "sources", r.sourceSchemes(), "sinks", r.sinkSchemes(),
                        "interceptors", r.interceptors().size(), "observers", r.observers().size(),
                        "blocks", r.specs().size(), "scheduledWorkflows", triggers.scheduled()));
            } else if (first.equals("runs")) {
                runs(ex, method, p);
            } else {
                error(ex, 404, "no route for " + method + " " + ex.getRequestURI().getPath());
            }
        } catch (InvalidDefinitionException e) {
            send(ex, 400, Map.of("error", "invalid workflow definition", "errors", e.errors()));
        } catch (IllegalArgumentException e) {
            error(ex, 400, e.getMessage());
        } catch (IllegalStateException e) {
            error(ex, 409, e.getMessage());
        } catch (Exception e) {
            error(ex, 500, e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            ex.close();
        }
    }

    private void workflows(HttpExchange ex, String method, String[] p) throws IOException {
        if (p.length == 1 && method.equals("GET")) {
            send(ex, 200, repository.findAll().stream()
                    .map(w -> Map.of("id", w.id(), "name", w.name() == null ? w.id() : w.name(), "steps", w.steps().size()))
                    .toList());
            return;
        }
        if (p.length < 2) {
            error(ex, 405, "method not allowed");
            return;
        }
        String id = p[1];
        if (p.length == 2) {
            switch (method) {
                case "GET" -> {
                    Optional<WorkflowDefinition> def = repository.find(id);
                    if (def.isPresent()) send(ex, 200, def.get()); else error(ex, 404, "workflow '" + id + "' not found");
                }
                case "PUT" -> {
                    if (!FileWorkflowRepository.isSafeId(id)) {
                        error(ex, 400, "workflow id may only contain letters, digits, '-' and '_'");
                        return;
                    }
                    WorkflowDefinition def = WorkflowJson.parse(body(ex));
                    if (def.id() != null && !def.id().isBlank() && !def.id().equals(id)) {
                        error(ex, 400, "id in body ('" + def.id() + "') does not match URL ('" + id + "')");
                        return;
                    }
                    def = def.withId(id);
                    engine.validator().validateOrThrow(def);
                    repository.save(def);
                    triggers.refreshSchedules();
                    send(ex, 200, def);
                }
                case "DELETE" -> {
                    if (repository.delete(id)) {
                        triggers.refreshSchedules();
                        send(ex, 204, null);
                    } else {
                        error(ex, 404, "workflow '" + id + "' not found");
                    }
                }
                default -> error(ex, 405, "method not allowed");
            }
            return;
        }
        if (p.length == 3 && p[2].equals("runs") && method.equals("POST")) {
            Optional<WorkflowDefinition> def = repository.find(id);
            if (def.isEmpty()) {
                error(ex, 404, "workflow '" + id + "' not found");
                return;
            }
            boolean dry = "true".equals(query(ex, "dryRun"));
            Run run = engine.start(def.get(), null, dry ? at.fhcampus.flowblocks.engine.RunOptions.dry()
                    : at.fhcampus.flowblocks.engine.RunOptions.DEFAULT);
            send(ex, 202, run.snapshot());
            return;
        }
        error(ex, 404, "no route");
    }

    private void customBlocks(HttpExchange ex, String method, String[] p) throws IOException {
        if (p.length == 1 && method.equals("GET")) {
            send(ex, 200, customBlocks.all());
        } else if (p.length == 2 && method.equals("PUT")) {
            CustomBlockDefinition def = JSON.readValue(body(ex), CustomBlockDefinition.class);
            if (def.type() != null && !def.type().equals(p[1])) {
                error(ex, 400, "type in body ('" + def.type() + "') does not match URL ('" + p[1] + "')");
                return;
            }
            def = new CustomBlockDefinition(p[1], def.label(), def.description(), def.params(), def.steps());
            send(ex, 200, customBlocks.define(def));
        } else if (p.length == 2 && method.equals("DELETE")) {
            customBlocks.delete(p[1]);
            send(ex, 204, null);
        } else {
            error(ex, 405, "method not allowed");
        }
    }

    private void assist(HttpExchange ex, String method, String action) throws IOException {
        switch (action) {
            case "search" -> {
                String q = query(ex, "q");
                send(ex, 200, finder.search(q == null ? "" : q, 6));
            }
            case "check" -> {
                if (!method.equals("POST")) { error(ex, 405, "use POST"); return; }
                WorkflowDefinition def = WorkflowJson.parse(body(ex));
                send(ex, 200, Map.of("validation", engine.validator().validate(def), "advice", advisor.advise(def)));
            }
            case "explain" -> {
                if (!method.equals("POST")) { error(ex, 405, "use POST"); return; }
                StepFailure f = JSON.readValue(body(ex), StepFailure.class);
                send(ex, 200, explainer.explain(f));
            }
            default -> error(ex, 404, "unknown assistant action '" + action + "'");
        }
    }

    private static String query(HttpExchange ex, String name) {
        String raw = ex.getRequestURI().getRawQuery();
        if (raw == null) {
            return null;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if (key.equals(name)) {
                return java.net.URLDecoder.decode(eq < 0 ? "" : pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void events(HttpExchange ex, String method, String[] p) throws IOException {
        if (p.length == 1 && method.equals("GET")) {
            send(ex, 200, engine.events().recent().stream().limit(50).toList());
        } else if (p.length == 2 && method.equals("POST")) {
            String body = body(ex);
            Map<String, Object> payload = body.isBlank() ? Map.of() : JSON.readValue(body, Map.class);
            triggers.publish(p[1], payload);
            send(ex, 202, engine.events().recent().get(0));
        } else {
            error(ex, 405, "use GET /events or POST /events/{name}");
        }
    }

    // ------------------------------------------------------------------ result files

    private static final long MAX_FILE = 2 * 1024 * 1024;

    private java.nio.file.Path outDir() {
        return engine.config().workDir().toAbsolutePath().normalize().resolve("out");
    }

    private void files(HttpExchange ex, String[] p) throws IOException {
        java.nio.file.Path out = outDir();
        if (p.length == 1) {
            java.util.List<Map<String, Object>> list = new java.util.ArrayList<>();
            if (java.nio.file.Files.isDirectory(out)) {
                try (var walk = java.nio.file.Files.walk(out)) {
                    for (java.nio.file.Path f : walk.filter(java.nio.file.Files::isRegularFile).toList()) {
                        Map<String, Object> m = new java.util.LinkedHashMap<>();
                        m.put("path", "out/" + out.relativize(f).toString().replace('\\', '/'));
                        m.put("size", java.nio.file.Files.size(f));
                        m.put("modified", java.nio.file.Files.getLastModifiedTime(f).toInstant().toString());
                        list.add(m);
                    }
                }
            }
            list.sort((a, b) -> String.valueOf(b.get("modified")).compareTo(String.valueOf(a.get("modified"))));
            send(ex, 200, list.size() > 300 ? list.subList(0, 300) : list);
            return;
        }
        if (p.length == 2 && p[1].equals("content")) {
            String rel = query(ex, "path");
            if (rel == null || !rel.startsWith("out/")) {
                error(ex, 400, "path must start with out/");
                return;
            }
            java.nio.file.Path file = outDir().resolve(rel.substring(4)).normalize();
            if (!file.startsWith(outDir()) || !java.nio.file.Files.isRegularFile(file)) {
                error(ex, 404, "no such result file: " + rel);
                return;
            }
            if (java.nio.file.Files.size(file) > MAX_FILE) {
                error(ex, 413, "file is larger than 2 MB, open it from the out folder");
                return;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file);
            String name = file.getFileName().toString();
            String lower = name.toLowerCase();
            String type = lower.endsWith(".json") ? "application/json" : lower.endsWith(".csv") ? "text/csv"
                    : lower.endsWith(".md") || lower.endsWith(".txt") || lower.endsWith(".jsonl") ? "text/plain"
                    : "application/octet-stream";
            ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
            if ("1".equals(query(ex, "download"))) {
                ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + name.replace("\"", "") + "\"");
            }
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream o = ex.getResponseBody()) {
                o.write(bytes);
            }
            return;
        }
        error(ex, 404, "no route");
    }

    /** Started at server start: interval triggers of saved workflows. */
    public void startSchedules() {
        triggers.refreshSchedules();
    }

    private void runs(HttpExchange ex, String method, String[] p) throws IOException {
        if (p.length < 2) {
            error(ex, 404, "run id missing");
            return;
        }
        Optional<Run> run = engine.run(p[1]);
        if (run.isEmpty()) {
            error(ex, 404, "run '" + p[1] + "' not found");
            return;
        }
        if (p.length == 2 && method.equals("GET")) {
            send(ex, 200, run.get().snapshot());
        } else if (p.length == 3 && p[2].equals("cancel") && method.equals("POST")) {
            if (engine.cancel(p[1])) {
                send(ex, 202, Map.of("cancelRequested", true));
            } else {
                error(ex, 409, "run is already " + run.get().status());
            }
        } else {
            error(ex, 404, "no route");
        }
    }

    // ------------------------------------------------------------------ helpers

    private void serveUi(HttpExchange ex) throws IOException {
        try (InputStream in = FlowServer.class.getResourceAsStream("/ui/index.html")) {
            if (in == null) {
                error(ex, 500, "UI resource missing");
                return;
            }
            byte[] html = in.readAllBytes();
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, html.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(html);
            }
        }
    }

    private static String body(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void error(HttpExchange ex, int status, String message) throws IOException {
        send(ex, status, Map.of("error", message == null ? "error" : message));
    }

    private static void send(HttpExchange ex, int status, Object body) throws IOException {
        if (body == null) {
            ex.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = JSON.writeValueAsBytes(body);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
