package at.fhcampus.flowblocks.engine;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.FlowEvent;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.RunObserver;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.StepInterceptor;
import at.fhcampus.flowblocks.core.StepInvocation;
import at.fhcampus.flowblocks.definition.DefinitionValidator;
import at.fhcampus.flowblocks.definition.ErrorPolicy;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * The orchestrator: loads a validated definition, resolves registered block types, executes the steps
 * and records run status and events. Knows nothing about concrete blocks - stays reusable.
 *
 * <p>Per step it applies, in this order: the interceptor chain (decorators, incl. dry run), the step's
 * timeout, the error policy (stop / skip / retry) and, if the run fails later, the step's compensation.
 */
public final class WorkflowEngine implements AutoCloseable {

    private static final int KEEP_RUNS = 300;

    private final BlockRegistry registry;
    private final DefinitionValidator validator;
    private final EngineConfig config;
    private final ExecutorService executor;
    private final ScheduledExecutorService timer;
    private final EventBus events = new EventBus();
    private final Map<String, Run> runs = new ConcurrentHashMap<>();
    private final Deque<String> runOrder = new ConcurrentLinkedDeque<>();

    public WorkflowEngine(BlockRegistry registry) {
        this(registry, EngineConfig.defaults());
    }

    public WorkflowEngine(BlockRegistry registry, EngineConfig config) {
        this.registry = registry;
        this.config = config;
        this.validator = new DefinitionValidator(registry);
        this.executor = Executors.newFixedThreadPool(Math.max(1, config.maxThreads()), daemon("flow-run"));
        this.timer = Executors.newSingleThreadScheduledExecutor(daemon("flow-timer"));
    }

    private static java.util.concurrent.ThreadFactory daemon(String name) {
        return r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        };
    }

    public BlockRegistry registry() {
        return registry;
    }

    public DefinitionValidator validator() {
        return validator;
    }

    public EngineConfig config() {
        return config;
    }

    /** The event channel of the choreography (block "emit", POST /events, triggers). */
    public EventBus events() {
        return events;
    }

    /** Validates and starts the workflow asynchronously. */
    public Run start(WorkflowDefinition definition) {
        return start(definition, null, RunOptions.DEFAULT);
    }

    public Run start(WorkflowDefinition definition, Consumer<RunEvent> listener) {
        return start(definition, listener, RunOptions.DEFAULT);
    }

    public Run start(WorkflowDefinition definition, Consumer<RunEvent> listener, RunOptions options) {
        validator.validateOrThrow(definition);
        String runId = UUID.randomUUID().toString();
        List<RunObserver> observers = registry.observers();
        Consumer<RunEvent> notify = e -> {
            for (RunObserver o : observers) {
                try {
                    o.onEvent(definition.id(), runId, e);
                } catch (RuntimeException ignored) {
                    // observers watch, they never change the run
                }
            }
            if (listener != null) listener.accept(e);
        };
        Run run = new Run(runId, definition.id(), notify);
        run.configure(options.startedBy(), options.dryRun());
        Map<String, Object> variables = new ConcurrentHashMap<>();
        options.variables().forEach((k, v) -> { if (k != null && v != null) variables.put(k, v); });
        run.bindVariables(variables);
        remember(run);
        run.attach(executor.submit(() -> execute(run, definition, variables, options)), variables);
        return run;
    }

    /** Validates, runs and waits until the run is finished. */
    public Run runAndWait(WorkflowDefinition definition, Consumer<RunEvent> listener) throws InterruptedException {
        Run run = start(definition, listener);
        run.await();
        return run;
    }

    public Run runAndWait(WorkflowDefinition definition) throws InterruptedException {
        return runAndWait(definition, RunOptions.DEFAULT);
    }

    public Run runAndWait(WorkflowDefinition definition, RunOptions options) throws InterruptedException {
        Run run = start(definition, null, options);
        run.await();
        return run;
    }

    public Optional<Run> run(String runId) {
        return Optional.ofNullable(runs.get(runId));
    }

    /** The most recent runs, newest first. */
    public List<Run.Summary> recentRuns(int limit) {
        List<Run.Summary> out = new ArrayList<>();
        for (String id : runOrder) {
            Run r = runs.get(id);
            if (r != null) out.add(r.summary());
            if (out.size() >= limit) break;
        }
        return out;
    }

    /** Sends the cancellation signal. Returns false if the run is unknown or already finished. */
    public boolean cancel(String runId) {
        Run run = runs.get(runId);
        return run != null && run.requestCancel();
    }

    @Override
    public void close() {
        executor.shutdownNow();
        timer.shutdownNow();
    }

    private void remember(Run run) {
        runs.put(run.id(), run);
        runOrder.addFirst(run.id());
        while (runOrder.size() > KEEP_RUNS) {
            String old = runOrder.pollLast();
            if (old != null) runs.remove(old);
        }
    }

    // ------------------------------------------------------------------ execution

    private void execute(Run run, WorkflowDefinition def, Map<String, Object> variables, RunOptions options) {
        run.markRunning();
        run.event(RunEvent.Type.RUN_STARTED, null, null, "workflow '" + def.id() + "' started by " + options.startedBy()
                + (options.dryRun() ? " (dry run: blocks with side effects are skipped)" : ""));
        Execution exec = new Execution(run, def, variables, options);
        try {
            exec.runSteps(def.steps(), "");
            run.event(RunEvent.Type.RUN_SUCCEEDED, null, null, "finished" + warningSuffix(run));
            run.finish(RunStatus.SUCCEEDED, null);
        } catch (RunCancelledException e) {
            run.event(RunEvent.Type.RUN_CANCELLED, null, null, "cancelled by request");
            run.finish(RunStatus.CANCELLED, null);
        } catch (StepFailedException e) {
            exec.compensate();
            run.event(RunEvent.Type.RUN_FAILED, e.failure().stepPath(), e.failure().stepId(), e.failure().toString());
            run.finish(RunStatus.FAILED, e.failure());
        } catch (Throwable t) {
            StepFailure f = new StepFailure("", null, null, t.getClass().getSimpleName(), String.valueOf(t.getMessage()), 1);
            run.event(RunEvent.Type.RUN_FAILED, null, null, "engine error: " + t);
            run.finish(RunStatus.FAILED, f);
        }
    }

    private static String warningSuffix(Run run) {
        int n = run.warnings().size();
        return n == 0 ? "" : " with " + n + " skipped error(s)";
    }

    /** A completed step that knows how to undo itself (saga). */
    private record Compensation(StepDefinition step, String path) {
    }

    /** Per-run execution state. */
    private final class Execution {
        private final Run run;
        private final WorkflowDefinition def;
        private final ErrorPolicy defaultPolicy;
        private final Map<String, Object> variables;
        private final RunOptions options;
        private final Deque<Compensation> compensations = new ArrayDeque<>();
        private final List<StepInterceptor> interceptors = new ArrayList<>();

        Execution(Run run, WorkflowDefinition def, Map<String, Object> variables, RunOptions options) {
            this.run = run;
            this.def = def;
            this.defaultPolicy = def.defaultPolicy();
            this.variables = variables;
            this.options = options;
            if (options.dryRun()) {
                interceptors.add(DRY_RUN);
            }
            interceptors.addAll(registry.interceptors());
        }

        void checkCancelled() {
            if (run.cancelRequested()) {
                throw new RunCancelledException(run.id());
            }
        }

        void runSteps(List<StepDefinition> steps, String parentPath) {
            for (StepDefinition step : steps) {
                checkCancelled();
                runStep(step, parentPath.isEmpty() ? step.id() : parentPath + "/" + step.id());
            }
        }

        private void runStep(StepDefinition step, String path) {
            if (!step.active()) {
                run.event(RunEvent.Type.STEP_DISABLED, path, step.id(), "disabled, skipped");
                return;
            }
            Block block = registry.require(step.type());
            ErrorPolicy policy = step.onError() != null ? step.onError() : defaultPolicy;
            int maxAttempts = policy.maxAttempts();
            long timeout = step.timeoutMs() == null ? 0 : step.timeoutMs();
            Exception last = null;

            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                checkCancelled();
                run.event(RunEvent.Type.STEP_STARTED, path, step.id(),
                        block.spec().type() + (attempt > 1 ? " (attempt " + attempt + "/" + maxAttempts + ")" : ""));
                long t0 = System.nanoTime();
                long deadline = timeout > 0 ? System.currentTimeMillis() + timeout : 0;
                DefaultStepContext ctx = new DefaultStepContext(this, step, block.spec(), path, attempt, deadline);
                AtomicBoolean timedOut = new AtomicBoolean();
                ScheduledFuture<?> watchdog = null;
                if (timeout > 0) {
                    Thread worker = Thread.currentThread();
                    watchdog = timer.schedule(() -> {
                        timedOut.set(true);
                        worker.interrupt(); // wakes blocking calls; the step then fails with a timeout
                    }, timeout, TimeUnit.MILLISECONDS);
                }
                try {
                    new Invocation(block, step, ctx, 0).proceed();
                    if (timedOut.get()) throw new StepTimeoutException(timeout);
                    run.event(RunEvent.Type.STEP_SUCCEEDED, path, step.id(),
                            "done in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
                    run.preview(path, preview(block.spec(), ctx));
                    if (!step.compensate().isEmpty()) {
                        compensations.push(new Compensation(step, path));
                    }
                    return;
                } catch (RunCancelledException | StepFailedException e) {
                    throw e; // cancellation and failures of nested steps bubble up unchanged
                } catch (InterruptedException e) {
                    if (!timedOut.get()) {
                        Thread.currentThread().interrupt();
                        throw new RunCancelledException(run.id());
                    }
                    last = new StepTimeoutException(timeout);
                } catch (Exception e) {
                    if (run.cancelRequested()) {
                        throw new RunCancelledException(run.id());
                    }
                    last = timedOut.get() && !(e instanceof StepTimeoutException) ? new StepTimeoutException(timeout) : e;
                } finally {
                    if (watchdog != null) {
                        watchdog.cancel(false);
                        if (timedOut.get()) Thread.interrupted(); // clear the flag for the next step
                    }
                }
                if (attempt < maxAttempts) {
                    run.event(RunEvent.Type.STEP_RETRY, path, step.id(),
                            "attempt " + attempt + " failed (" + describe(last) + "), retrying");
                    sleepQuietly(policy.backoffMs());
                }
            }

            StepFailure failure = new StepFailure(path, step.id(), step.type(),
                    last.getClass().getSimpleName(), String.valueOf(last.getMessage()), maxAttempts);
            if (policy.finalAction() == ErrorPolicy.Action.SKIP) {
                run.addWarning(failure);
                run.event(RunEvent.Type.STEP_SKIPPED, path, step.id(), "error ignored by policy: " + describe(last));
                return;
            }
            run.event(RunEvent.Type.STEP_FAILED, path, step.id(), describe(last));
            throw new StepFailedException(failure, last);
        }

        /** Saga: undo completed steps in reverse order. Problems while undoing become warnings. */
        void compensate() {
            if (compensations.isEmpty()) {
                return;
            }
            run.event(RunEvent.Type.COMPENSATION_STARTED, null, null,
                    "undoing " + compensations.size() + " completed step(s) in reverse order");
            while (!compensations.isEmpty()) {
                Compensation c = compensations.pop();
                try {
                    runSteps(c.step().compensate(), c.path() + "/compensate");
                } catch (StepFailedException e) {
                    run.addWarning(e.failure());
                } catch (RunCancelledException e) {
                    break;
                }
            }
            run.markCompensated();
            run.event(RunEvent.Type.COMPENSATION_FINISHED, null, null, "compensation finished");
        }

        void emit(String name, Map<String, Object> payload, String path, String stepId) {
            FlowEvent event = new FlowEvent(name, deepCopy(payload), def.id(), run.id(),
                    options.eventDepth() + 1, Instant.now().toString());
            run.event(RunEvent.Type.EVENT_EMITTED, path, stepId, "event '" + name + "' with " + payload.keySet());
            events.publish(event);
        }

        private Map<String, Object> preview(BlockSpec spec, DefaultStepContext ctx) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (ParamSpec p : spec.params()) {
                if (p.role() == ParamRole.WRITES || p.role() == ParamRole.UPDATES) {
                    String var = ctx.text(p.name());
                    if (var != null && variables.containsKey(var)) {
                        out.put(var, previewValue(variables.get(var)));
                    }
                }
            }
            return out;
        }

        void sleepQuietly(long ms) {
            try {
                long end = System.currentTimeMillis() + ms;
                while (System.currentTimeMillis() < end) {
                    checkCancelled();
                    Thread.sleep(Math.min(25, Math.max(1, end - System.currentTimeMillis())));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RunCancelledException(run.id());
            }
        }

        Run run() { return run; }
        Map<String, Object> variables() { return variables; }
        EngineConfig config() { return config; }
        RunOptions options() { return options; }
        BlockRegistry registry() { return registry; }

        /** Chain of responsibility over the interceptors; the last link executes the block. */
        private final class Invocation implements StepInvocation {
            private final Block block;
            private final StepDefinition step;
            private final StepContext ctx;
            private final int index;

            Invocation(Block block, StepDefinition step, StepContext ctx, int index) {
                this.block = block;
                this.step = step;
                this.ctx = ctx;
                this.index = index;
            }

            @Override public Block block() { return block; }
            @Override public StepDefinition step() { return step; }
            @Override public StepContext context() { return ctx; }
            @Override public boolean dryRun() { return options.dryRun(); }

            @Override
            public void proceed() throws Exception {
                if (index < interceptors.size()) {
                    interceptors.get(index).around(new Invocation(block, step, ctx, index + 1));
                } else {
                    block.execute(ctx);
                }
            }
        }
    }

    /** Built-in interceptor: in a dry run, blocks with side effects are not executed. */
    static final StepInterceptor DRY_RUN = call -> {
        if (call.block().hasSideEffects()) {
            call.context().log("dry run: skipped, '" + call.block().type() + "' would change something outside the run");
            return;
        }
        call.proceed();
    };

    private static Object previewValue(Object v) {
        if (v instanceof List<?> list) {
            List<Object> rows = new ArrayList<>();
            for (Object row : list.subList(0, Math.min(10, list.size()))) {
                if (row instanceof Map<?, ?> m) {
                    Map<String, Object> flat = new LinkedHashMap<>();
                    m.forEach((k, x) -> flat.put(String.valueOf(k), x instanceof Collection<?> c ? "[" + c.size() + " items]" : x));
                    rows.add(flat);
                } else {
                    rows.add(row);
                }
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("count", list.size());
            out.put("rows", rows);
            return out;
        }
        return v;
    }

    @SuppressWarnings("unchecked")
    static <T> T deepCopy(T value) {
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> copy = new LinkedHashMap<>();
            m.forEach((k, v) -> copy.put(String.valueOf(k), deepCopy(v)));
            return (T) copy;
        }
        if (value instanceof List<?> l) {
            List<Object> copy = new ArrayList<>();
            l.forEach(v -> copy.add(deepCopy(v)));
            return (T) copy;
        }
        return value;
    }

    private static String describe(Throwable e) {
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }

    /** StepContext implementation handed to blocks. */
    private static final class DefaultStepContext implements at.fhcampus.flowblocks.core.StepContext {
        private final Execution exec;
        private final StepDefinition step;
        private final at.fhcampus.flowblocks.core.BlockSpec spec;
        private final String path;
        private final int attempt;
        private final long deadline; // 0 = no timeout

        DefaultStepContext(Execution exec, StepDefinition step, at.fhcampus.flowblocks.core.BlockSpec spec,
                           String path, int attempt, long deadline) {
            this.exec = exec;
            this.step = step;
            this.spec = spec;
            this.path = path;
            this.attempt = attempt;
            this.deadline = deadline;
        }

        @Override public String runId() { return exec.run().id(); }
        @Override public String stepId() { return step.id(); }
        @Override public String stepPath() { return path; }
        @Override public int attempt() { return attempt; }

        private Object raw0(String name) {
            Object v = step.params().get(name);
            if (v == null || v.toString().isBlank()) {
                v = spec.param(name).map(at.fhcampus.flowblocks.core.ParamSpec::defaultValue).orElse(null);
            }
            return v;
        }

        @Override
        public String text(String name) {
            Object v = raw0(name);
            return v == null ? null : resolve0(v.toString());
        }

        @Override
        public double number(String name) {
            Object v = raw0(name);
            if (v instanceof Number n) {
                return n.doubleValue();
            }
            String s = text(name);
            if (s == null) {
                throw new IllegalArgumentException("parameter '" + name + "' has no value");
            }
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("parameter '" + name + "' is not a number: '" + s + "'");
            }
        }

        @Override
        public boolean bool(String name) {
            Object v = raw0(name);
            if (v instanceof Boolean b) {
                return b;
            }
            String s = text(name);
            return s != null && s.trim().equalsIgnoreCase("true");
        }

        @Override
        public Object raw(String name) {
            return raw0(name);
        }

        @Override
        public String resolve(String text) {
            return text == null ? null : resolve0(text);
        }

        @Override
        public java.time.LocalDate today() {
            return java.time.LocalDate.now(exec.config().clock());
        }

        @Override
        public List<String> list(String name) {
            String s = text(name);
            if (s == null) {
                return List.of();
            }
            return java.util.Arrays.stream(s.split("[,+]")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        }

        /** Replaces ${var:x} and ${secret:X} placeholders. */
        private String resolve0(String s) {
            if (!s.contains("${")) {
                return s;
            }
            StringBuilder out = new StringBuilder();
            int i = 0;
            while (i < s.length()) {
                int start = s.indexOf("${", i);
                int end = start < 0 ? -1 : s.indexOf('}', start);
                if (start < 0 || end < 0) {
                    out.append(s.substring(i));
                    break;
                }
                out.append(s, i, start);
                String key = s.substring(start + 2, end);
                out.append(lookup(key));
                i = end + 1;
            }
            return out.toString();
        }

        private String lookup(String key) {
            if (key.startsWith("var:")) {
                Object v = exec.variables().get(key.substring(4));
                if (v instanceof java.util.Collection<?> c) {
                    return String.valueOf(c.size());
                }
                return v == null ? "" : formatValue(v);
            }
            if (key.startsWith("secret:")) {
                String name = key.substring(7);
                String v = exec.config().secretResolver().apply(name);
                if (v == null) {
                    throw new IllegalStateException("secret '" + name + "' is not configured");
                }
                return v;
            }
            throw new IllegalArgumentException("unknown placeholder '${" + key + "}' (use ${var:name} or ${secret:NAME})");
        }

        @Override
        public Object get(String variable) {
            return exec.variables().get(variable);
        }

        @Override
        public void set(String variable, Object value) {
            if (value == null) {
                exec.variables().remove(variable);
            } else {
                exec.variables().put(variable, value);
            }
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> records(String variable) {
            Object v = exec.variables().get(variable);
            if (v == null) {
                throw new IllegalStateException("variable '" + variable + "' does not exist - did a previous step produce it?");
            }
            if (!(v instanceof List<?>)) {
                throw new IllegalStateException("variable '" + variable + "' is not a list of records");
            }
            return (List<Map<String, Object>>) v;
        }

        @Override
        public java.nio.file.Path resolvePath(String file) {
            java.nio.file.Path p = java.nio.file.Path.of(file);
            return p.isAbsolute() ? p : exec.config().workDir().resolve(p).normalize();
        }

        @Override
        public void log(String message) {
            exec.run().event(RunEvent.Type.LOG, path, step.id(), message);
        }

        @Override
        public void checkCancelled() {
            exec.checkCancelled();
            if (deadline > 0 && System.currentTimeMillis() > deadline) {
                throw new StepTimeoutException(step.timeoutMs());
            }
        }

        @Override
        public void sleep(long millis) throws InterruptedException {
            long end = System.currentTimeMillis() + millis;
            while (true) {
                checkCancelled();
                long left = end - System.currentTimeMillis();
                if (left <= 0) {
                    return;
                }
                Thread.sleep(Math.min(left, 25));
            }
        }

        @Override
        public boolean dryRun() {
            return exec.options().dryRun();
        }

        @Override
        public void emit(String name, Map<String, Object> payload) {
            exec.emit(name, payload, path, step.id());
        }

        @Override
        public List<Map<String, Object>> readData(String location) throws Exception {
            Locations.Location loc = Locations.parse(resolve0(location));
            at.fhcampus.flowblocks.core.DataSource source = exec.registry().source(loc.scheme()).orElseThrow(() ->
                    new IllegalArgumentException("no data source for '" + loc.scheme() + ":' (available: "
                            + String.join(", ", exec.registry().sourceSchemes()) + ")"));
            return source.read(loc.path(), loc.options(), this);
        }

        @Override
        public int writeData(String location, Object value) throws Exception {
            Locations.Location loc = Locations.parse(resolve0(location));
            at.fhcampus.flowblocks.core.DataSink sink = exec.registry().sink(loc.scheme()).orElseThrow(() ->
                    new IllegalArgumentException("no data sink for '" + loc.scheme() + ":' (available: "
                            + String.join(", ", exec.registry().sinkSchemes()) + ")"));
            return sink.write(loc.path(), loc.options(), value, this);
        }

        @Override
        public void runChildren() {
            exec.runSteps(step.children(), path);
        }

        @Override
        public List<StepDefinition> children() {
            return step.children();
        }

        @Override
        public Map<String, Object> variables() {
            return java.util.Collections.unmodifiableMap(exec.variables());
        }

        @Override
        public void runSteps(List<StepDefinition> steps) {
            exec.runSteps(steps, path);
        }

        static String formatValue(Object v) {
            if (v instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)) {
                return String.valueOf(d.longValue());
            }
            return v.toString();
        }
    }
}
