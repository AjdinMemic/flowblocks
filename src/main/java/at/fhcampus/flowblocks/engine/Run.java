package at.fhcampus.flowblocks.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** State of one workflow execution. Thread-safe: written by the engine thread, read by API/UI. */
public final class Run {

    private final String id;
    private final String workflowId;
    private final Consumer<RunEvent> listener;
    private final List<RunEvent> events = new CopyOnWriteArrayList<>();
    private final List<StepFailure> warnings = new CopyOnWriteArrayList<>();
    private final AtomicBoolean cancelRequested = new AtomicBoolean();
    private final AtomicLong seq = new AtomicLong();
    private final CountDownLatch done = new CountDownLatch(1);

    private volatile RunStatus status = RunStatus.PENDING;
    private volatile Instant startedAt;
    private volatile Instant finishedAt;
    private volatile StepFailure failure;
    private volatile Map<String, Object> variables = Map.of();
    private volatile Future<?> future;
    private volatile String startedBy = "user";
    private volatile boolean dryRun;
    private volatile boolean compensated;
    private final Map<String, Map<String, Object>> previews = new java.util.concurrent.ConcurrentHashMap<>();

    Run(String id, String workflowId, Consumer<RunEvent> listener) {
        this.id = id;
        this.workflowId = workflowId;
        this.listener = listener == null ? e -> { } : listener;
    }

    // ---------- read API ----------

    public String id() { return id; }
    public String workflowId() { return workflowId; }
    public RunStatus status() { return status; }
    public StepFailure failure() { return failure; }
    public List<StepFailure> warnings() { return List.copyOf(warnings); }
    public List<RunEvent> events() { return List.copyOf(events); }
    public boolean cancelRequested() { return cancelRequested.get(); }

    /** Read-only view of the run variables (live while running). */
    public Map<String, Object> variables() { return java.util.Collections.unmodifiableMap(variables); }

    public boolean await(long timeout, TimeUnit unit) throws InterruptedException {
        return done.await(timeout, unit);
    }

    public void await() throws InterruptedException {
        done.await();
    }

    /** Serializable snapshot for the REST API / UI. */
    public Snapshot snapshot() {
        Instant start = startedAt;
        Instant end = finishedAt;
        Long duration = start == null ? null : Duration.between(start, end == null ? Instant.now() : end).toMillis();
        return new Snapshot(id, workflowId, status, str(start), str(end), duration, startedBy, dryRun, compensated,
                failure, warnings(), summarize(variables), events(), new java.util.TreeMap<>(previews));
    }

    /**
     * @param previews data after each step: step path -> variable -> {count, rows (first 10)} or value
     */
    public record Snapshot(String id, String workflowId, RunStatus status, String startedAt, String finishedAt,
                           Long durationMs, String startedBy, boolean dryRun, boolean compensated,
                           StepFailure failure, List<StepFailure> warnings,
                           Map<String, String> variables, List<RunEvent> events,
                           Map<String, Map<String, Object>> previews) {
    }

    /** Short form for run lists. */
    public record Summary(String id, String workflowId, RunStatus status, String startedAt, Long durationMs,
                          String startedBy, boolean dryRun) {
    }

    public Summary summary() {
        Snapshot s = snapshot();
        return new Summary(id, workflowId, status, s.startedAt(), s.durationMs(), startedBy, dryRun);
    }

    public String startedBy() { return startedBy; }
    public boolean dryRun() { return dryRun; }
    public boolean compensated() { return compensated; }
    public Map<String, Map<String, Object>> previews() { return java.util.Collections.unmodifiableMap(previews); }

    void configure(String origin, boolean dry) {
        this.startedBy = origin;
        this.dryRun = dry;
    }

    void markCompensated() {
        this.compensated = true;
    }

    void preview(String stepPath, Map<String, Object> data) {
        if (!data.isEmpty()) previews.put(stepPath, data);
    }

    // ---------- engine-side mutation (package private) ----------

    void attach(Future<?> f, Map<String, Object> vars) {
        this.future = f;
        this.variables = vars;
    }

    void bindVariables(Map<String, Object> vars) {
        this.variables = vars;
    }

    void markRunning() {
        startedAt = Instant.now();
        status = RunStatus.RUNNING;
    }

    void finish(RunStatus finalStatus, StepFailure failure) {
        this.failure = failure;
        this.finishedAt = Instant.now();
        this.status = finalStatus;
        done.countDown();
    }

    void addWarning(StepFailure w) {
        warnings.add(w);
    }

    void event(RunEvent.Type type, String stepPath, String stepId, String message) {
        RunEvent e = new RunEvent(seq.incrementAndGet(), Instant.now().toString(), type, stepPath, stepId, message);
        events.add(e);
        try {
            listener.accept(e);
        } catch (RuntimeException ignored) {
            // a broken listener must never break the run
        }
    }

    boolean requestCancel() {
        if (status.terminal()) {
            return false;
        }
        cancelRequested.set(true);
        Future<?> f = future;
        if (f != null) {
            f.cancel(true); // interrupts blocking steps
        }
        return true;
    }

    // ---------- helpers ----------

    private static String str(Instant i) {
        return i == null ? null : i.toString();
    }

    private static Map<String, String> summarize(Map<String, Object> vars) {
        Map<String, String> out = new LinkedHashMap<>();
        new ArrayList<>(vars.keySet()).stream().sorted().forEach(k -> {
            Object v = vars.get(k);
            if (v instanceof Collection<?> c) {
                out.put(k, "list (" + c.size() + " items)");
            } else if (v != null) {
                String s = v instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)
                        ? String.valueOf(d.longValue()) : v.toString();
                out.put(k, s.length() > 80 ? s.substring(0, 77) + "..." : s);
            }
        });
        return out;
    }
}
