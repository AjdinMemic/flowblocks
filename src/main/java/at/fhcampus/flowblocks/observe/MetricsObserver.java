package at.fhcampus.flowblocks.observe;

import at.fhcampus.flowblocks.core.RunObserver;
import at.fhcampus.flowblocks.engine.RunEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Counts runs by outcome and measures steps per block type. Shown at GET /metrics. */
public final class MetricsObserver implements RunObserver {

    private static final class BlockStats {
        final AtomicLong runs = new AtomicLong();
        final AtomicLong failures = new AtomicLong();
        final AtomicLong retries = new AtomicLong();
        final AtomicLong totalMs = new AtomicLong();
    }

    private final Map<String, AtomicLong> runs = new ConcurrentHashMap<>();
    private final Map<String, BlockStats> blocks = new ConcurrentHashMap<>();
    private final Map<String, long[]> started = new ConcurrentHashMap<>(); // run|path -> start time
    private final Map<String, String> typeOf = new ConcurrentHashMap<>();  // run|path -> block type

    @Override
    public void onEvent(String workflowId, String runId, RunEvent e) {
        String key = runId + "|" + e.stepPath();
        switch (e.type()) {
            case RUN_STARTED -> count("started");
            case RUN_SUCCEEDED -> count("succeeded");
            case RUN_FAILED -> count("failed");
            case RUN_CANCELLED -> count("cancelled");
            case STEP_STARTED -> {
                started.put(key, new long[]{System.nanoTime()});
                typeOf.put(key, e.message() == null ? "?" : e.message().split(" ")[0]);
            }
            case STEP_RETRY -> stats(typeOf.getOrDefault(key, "?")).retries.incrementAndGet();
            case STEP_SUCCEEDED, STEP_FAILED, STEP_SKIPPED -> {
                long[] t0 = started.remove(key);
                BlockStats s = stats(typeOf.getOrDefault(key, "?"));
                s.runs.incrementAndGet();
                if (e.type() != RunEvent.Type.STEP_SUCCEEDED) s.failures.incrementAndGet();
                if (t0 != null) s.totalMs.addAndGet((System.nanoTime() - t0[0]) / 1_000_000);
                typeOf.remove(key);
            }
            default -> { }
        }
    }

    private void count(String outcome) {
        runs.computeIfAbsent(outcome, k -> new AtomicLong()).incrementAndGet();
    }

    private BlockStats stats(String type) {
        return blocks.computeIfAbsent(type, k -> new BlockStats());
    }

    public Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Long> r = new TreeMap<>();
        runs.forEach((k, v) -> r.put(k, v.get()));
        out.put("runs", r);
        Map<String, Object> b = new TreeMap<>();
        blocks.forEach((type, s) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("steps", s.runs.get());
            m.put("failures", s.failures.get());
            m.put("retries", s.retries.get());
            m.put("avgMs", s.runs.get() == 0 ? 0 : s.totalMs.get() / s.runs.get());
            b.put(type, m);
        });
        out.put("blocks", b);
        return out;
    }
}
