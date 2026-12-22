package at.fhcampus.flowblocks.cli;

import at.fhcampus.flowblocks.api.FlowServer;
import at.fhcampus.flowblocks.blocks.custom.CustomBlockService;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.definition.InvalidDefinitionException;
import at.fhcampus.flowblocks.definition.ValidationError;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import at.fhcampus.flowblocks.engine.EngineConfig;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunStatus;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import at.fhcampus.flowblocks.store.FileWorkflowRepository;

import java.nio.file.Path;
import java.util.List;

/**
 * Command line entry point.
 * <pre>
 *   flowblocks serve [--port 8080] [--store workflows] [--workdir .]
 *   flowblocks run &lt;workflow.json&gt; [--workdir dir]
 *   flowblocks validate &lt;workflow.json&gt;
 *   flowblocks blocks
 * </pre>
 */
public final class Main {

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            usage();
            return;
        }
        BlockRegistry registry = BlockRegistry.withDiscoveredPacks();
        Path workDir = Path.of(option(args, "--workdir", "."));
        EngineConfig config = EngineConfig.defaults().withWorkDir(workDir);

        switch (args[0]) {
            case "serve" -> serve(registry, config, args);
            case "run" -> {
                new CustomBlockService(registry, new at.fhcampus.flowblocks.store.InMemoryWorkflowRepository(),
                        Path.of(option(args, "--blocks", "blocks"))).loadAll()
                        .forEach(p -> System.err.println("could not load block " + p));
                System.exit(run(registry, config, requireFile(args), args));
            }
            case "validate" -> System.exit(validate(registry, requireFile(args)));
            case "blocks" -> listBlocks(registry);
            default -> usage();
        }
    }

    private static void serve(BlockRegistry registry, EngineConfig config, String[] args) throws Exception {
        int port = Integer.parseInt(option(args, "--port", "8080"));
        Path store = Path.of(option(args, "--store", "workflows"));
        Path blocks = Path.of(option(args, "--blocks", "blocks"));
        WorkflowEngine engine = new WorkflowEngine(registry, config);
        FileWorkflowRepository repository = new FileWorkflowRepository(store);
        CustomBlockService custom = new CustomBlockService(registry, repository, blocks);
        custom.loadAll().forEach(p -> System.err.println("could not load block " + p));
        addAudit(registry, args);
        FlowServer server = new FlowServer(engine, repository, custom, port);
        server.start();
        server.startSchedules();
        System.out.println("FlowBlocks running:  http://localhost:" + server.port());
        System.out.println("workflows stored in: " + store.toAbsolutePath());
        System.out.println("My Blocks stored in: " + blocks.toAbsolutePath() + " (" + custom.all().size() + " loaded)");
        System.out.println("files resolved from: " + config.workDir().toAbsolutePath());
        System.out.println("plugins:             " + String.join(", ", registry.plugins()));
        Thread.currentThread().join();
    }

    private static int run(BlockRegistry registry, EngineConfig config, Path file, String[] args) throws Exception {
        WorkflowDefinition def = WorkflowJson.read(file);
        addAudit(registry, args);
        boolean dry = java.util.Arrays.asList(args).contains("--dry-run");
        try (WorkflowEngine engine = new WorkflowEngine(registry, config)) {
            Run run = engine.start(def, e -> System.out.println(e), dry
                    ? at.fhcampus.flowblocks.engine.RunOptions.dry() : at.fhcampus.flowblocks.engine.RunOptions.DEFAULT);
            run.await();
            System.out.println();
            System.out.println("status: " + run.status());
            run.warnings().forEach(w -> System.out.println("warning: " + w));
            if (run.failure() != null) {
                System.out.println("error:  " + run.failure());
            }
            return run.status() == RunStatus.SUCCEEDED ? 0 : 1;
        } catch (InvalidDefinitionException e) {
            System.err.println(e.getMessage());
            return 2;
        }
    }

    private static int validate(BlockRegistry registry, Path file) throws Exception {
        WorkflowDefinition def = WorkflowJson.read(file);
        List<ValidationError> errors = new WorkflowEngine(registry).validator().validate(def);
        if (errors.isEmpty()) {
            System.out.println("OK - " + def.steps().size() + " top-level step(s)");
            return 0;
        }
        errors.forEach(e -> System.out.println("ERROR " + e));
        return 2;
    }

    private static void listBlocks(BlockRegistry registry) {
        System.out.println("plugins: " + String.join(", ", registry.plugins()) + "   data: " + registry.sourceSchemes());
        for (BlockSpec s : registry.specs()) {
            System.out.printf("%-18s [%s]%s  %s%n", s.type(), s.category(), s.container() ? " (container)" : "", s.label());
            for (ParamSpec p : s.params()) {
                System.out.printf("    %-12s %-7s %s%s%n", p.name(), p.type(),
                        p.required() ? "required " : "", p.defaultValue() == null ? "" : "default=" + p.defaultValue());
            }
        }
    }

    /** --audit out/audit.jsonl [--audit-events STEP_FAILED,RUN_FAILED] adds an audit log observer. */
    private static void addAudit(BlockRegistry registry, String[] args) {
        String file = option(args, "--audit", null);
        if (file == null) return;
        java.util.Set<at.fhcampus.flowblocks.engine.RunEvent.Type> types = new java.util.HashSet<>();
        String filter = option(args, "--audit-events", "");
        for (String t : filter.split(",")) {
            if (!t.isBlank()) types.add(at.fhcampus.flowblocks.engine.RunEvent.Type.valueOf(t.trim().toUpperCase()));
        }
        registry.registerObserver(new at.fhcampus.flowblocks.observe.AuditLogObserver(Path.of(file), types));
        System.out.println("audit log:           " + Path.of(file).toAbsolutePath() + (types.isEmpty() ? "" : " " + types));
    }

    private static Path requireFile(String[] args) {
        if (args.length < 2) {
            usage();
            System.exit(2);
        }
        return Path.of(args[1]);
    }

    private static String option(String[] args, String name, String def) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(name)) {
                return args[i + 1];
            }
        }
        return def;
    }

    private static void usage() {
        System.out.println("""
                FlowBlocks - Scratch-like workflow engine
                  serve    [--port 8080] [--store workflows] [--blocks blocks] [--workdir .] [--audit file]
                           start block editor + API (http://localhost:8080)
                  run      <workflow.json> [--workdir dir] [--dry-run] [--audit file]
                           run a workflow in the terminal
                  validate <workflow.json>                                   check a definition
                  blocks                                                     list available blocks""");
    }
}
