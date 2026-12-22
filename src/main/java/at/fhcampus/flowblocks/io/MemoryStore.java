package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.DataSink;
import at.fhcampus.flowblocks.core.DataSource;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "memory:name" - data kept in the server process, shared by all runs (until restart). Handy for tests and for
 * handing data from one workflow to another without files. Values are copied on read and write.
 */
public final class MemoryStore {

    private final Map<String, Object> data = new ConcurrentHashMap<>();

    DataSource source() {
        return new DataSource() {
            @Override
            public String scheme() {
                return "memory";
            }

            @Override
            @SuppressWarnings("unchecked")
            public List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) {
                Object v = data.get(location);
                if (v == null) {
                    throw new IllegalArgumentException("nothing stored under memory:" + location
                            + " (stored: " + String.join(", ", data.keySet()) + ")");
                }
                return (List<Map<String, Object>>) copy(v);
            }
        };
    }

    DataSink sink() {
        return new DataSink() {
            @Override
            public String scheme() {
                return "memory";
            }

            @Override
            public int write(String location, Map<String, String> options, Object value, StepContext ctx) {
                data.put(location, copy(value instanceof List<?> ? value : List.of(Map.of("value", value))));
                return value instanceof Collection<?> c ? c.size() : 1;
            }
        };
    }

    private static Object copy(Object v) {
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> c = new LinkedHashMap<>();
            m.forEach((k, x) -> c.put(String.valueOf(k), copy(x)));
            return c;
        }
        if (v instanceof List<?> l) {
            List<Object> c = new ArrayList<>();
            l.forEach(x -> c.add(copy(x)));
            return c;
        }
        return v;
    }
}
