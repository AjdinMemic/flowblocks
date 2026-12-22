package at.fhcampus.flowblocks.coordination;

import at.fhcampus.flowblocks.core.FlowEvent;
import at.fhcampus.flowblocks.definition.WorkflowDefinition;
import at.fhcampus.flowblocks.engine.EventBus;
import at.fhcampus.flowblocks.engine.Run;
import at.fhcampus.flowblocks.engine.RunOptions;
import at.fhcampus.flowblocks.engine.WorkflowEngine;
import at.fhcampus.flowblocks.store.WorkflowRepository;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Starts saved workflows without a user:
 * <ul>
 *   <li><b>on event</b> (choreography): every workflow whose trigger matches an event's name starts and
 *       receives the payload as run variables, plus {@code event} and {@code eventSource}.</li>
 *   <li><b>every interval</b>: e.g. "30s", "5m", "1h". A new run only starts when the previous one finished.</li>
 * </ul>
 * Event chains are limited to {@link #MAX_DEPTH} hops, so two workflows that trigger each other cannot loop forever.
 */
public final class TriggerService implements AutoCloseable {

    public static final int MAX_DEPTH = 5;
    private static final Pattern DURATION = Pattern.compile("(\\d+)\\s*(s|m|h|d)?");

    private final WorkflowEngine engine;
    private final WorkflowRepository workflows;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "flow-schedule");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, ScheduledFuture<?>> schedules = new ConcurrentHashMap<>();
    private final Map<String, Run> lastScheduledRun = new ConcurrentHashMap<>();

    public TriggerService(WorkflowEngine engine, WorkflowRepository workflows) {
        this.engine = engine;
        this.workflows = workflows;
        engine.events().handle(this::onEvent);
    }

    /** Publishes an event from outside a workflow (REST, CLI). */
    public void publish(String name, Map<String, Object> payload) {
        engine.events().publish(new FlowEvent(name, payload == null ? Map.of() : payload, null, null, 0,
                java.time.Instant.now().toString()));
    }

    private EventBus.Delivery onEvent(FlowEvent event) {
        List<String> started = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        for (WorkflowDefinition def : workflows.findAll()) {
            boolean listens = def.triggers().stream().anyMatch(t -> t.on() != null && matches(t.on(), event.name()));
            if (!listens) continue;
            if (event.depth() > MAX_DEPTH) {
                notes.add("not starting '" + def.id() + "': event chain deeper than " + MAX_DEPTH + " (cycle?)");
                continue;
            }
            Map<String, Object> vars = new LinkedHashMap<>(event.payload());
            vars.put("event", event.name());
            if (event.sourceWorkflow() != null) vars.put("eventSource", event.sourceWorkflow());
            try {
                Run run = engine.start(def, null, new RunOptions(false, vars, event.depth(), "event " + event.name()));
                started.add(def.id() + ":" + run.id());
            } catch (RuntimeException e) {
                notes.add("could not start '" + def.id() + "': " + e.getMessage());
            }
        }
        return new EventBus.Delivery(event, started, notes.isEmpty() ? null : String.join("; ", notes));
    }

    static boolean matches(String pattern, String name) {
        return pattern.endsWith("*") ? name.startsWith(pattern.substring(0, pattern.length() - 1)) : pattern.equals(name);
    }

    /** (Re)creates the interval schedules from the saved workflows. Call after a workflow was saved or deleted. */
    public synchronized void refreshSchedules() {
        schedules.values().forEach(f -> f.cancel(false));
        schedules.clear();
        for (WorkflowDefinition def : workflows.findAll()) {
            for (WorkflowDefinition.Trigger t : def.triggers()) {
                if (t.every() == null) continue;
                Duration d = parseDuration(t.every());
                String id = def.id();
                schedules.put(id, scheduler.scheduleAtFixedRate(() -> runScheduled(id, t.every()),
                        d.toMillis(), d.toMillis(), TimeUnit.MILLISECONDS));
            }
        }
    }

    private void runScheduled(String id, String every) {
        Run previous = lastScheduledRun.get(id);
        if (previous != null && !previous.status().terminal()) return; // do not pile up runs
        workflows.find(id).ifPresent(def -> {
            try {
                lastScheduledRun.put(id, engine.start(def, null, new RunOptions(false, Map.of(), 0, "schedule every " + every)));
            } catch (RuntimeException ignored) {
                // invalid definitions are reported when saving
            }
        });
    }

    /** "30s", "5m", "1h", "2d" or plain seconds. */
    public static Duration parseDuration(String text) {
        Matcher m = DURATION.matcher(text == null ? "" : text.trim());
        if (!m.matches()) throw new IllegalArgumentException("'" + text + "' is not a duration, use e.g. 30s, 5m, 1h");
        long n = Long.parseLong(m.group(1));
        return switch (m.group(2) == null ? "s" : m.group(2)) {
            case "m" -> Duration.ofMinutes(n);
            case "h" -> Duration.ofHours(n);
            case "d" -> Duration.ofDays(n);
            default -> Duration.ofSeconds(n);
        };
    }

    public List<String> scheduled() {
        return new ArrayList<>(schedules.keySet());
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
