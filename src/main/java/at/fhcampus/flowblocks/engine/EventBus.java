package at.fhcampus.flowblocks.engine;

import at.fhcampus.flowblocks.core.FlowEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Publish/subscribe channel for the choreography. Publishers do not know who listens; subscribers decide
 * locally what to do. Keeps the last events for observability.
 */
public final class EventBus {

    /** An event plus what it caused, for the event log. */
    public record Delivery(FlowEvent event, List<String> startedRuns, String note) {
    }

    private static final int HISTORY = 200;

    private final List<Consumer<FlowEvent>> subscribers = new CopyOnWriteArrayList<>();
    private final List<Delivery> history = Collections.synchronizedList(new ArrayList<>());
    private final List<java.util.function.Function<FlowEvent, Delivery>> handlers = new CopyOnWriteArrayList<>();

    public void subscribe(Consumer<FlowEvent> subscriber) {
        subscribers.add(subscriber);
    }

    /** A handler that reports what it did (used by the trigger service for the event log). */
    public void handle(java.util.function.Function<FlowEvent, Delivery> handler) {
        handlers.add(handler);
    }

    public void publish(FlowEvent event) {
        List<String> started = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        for (var h : handlers) {
            try {
                Delivery d = h.apply(event);
                if (d != null) {
                    started.addAll(d.startedRuns());
                    if (d.note() != null) notes.add(d.note());
                }
            } catch (RuntimeException e) {
                notes.add("handler failed: " + e.getMessage());
            }
        }
        for (var s : subscribers) {
            try {
                s.accept(event);
            } catch (RuntimeException ignored) {
                // a subscriber must never break the publisher
            }
        }
        synchronized (history) {
            history.add(new Delivery(event, started, notes.isEmpty() ? null : String.join("; ", notes)));
            if (history.size() > HISTORY) history.remove(0);
        }
    }

    /** Newest first. */
    public List<Delivery> recent() {
        synchronized (history) {
            List<Delivery> copy = new ArrayList<>(history);
            Collections.reverse(copy);
            return copy;
        }
    }
}
