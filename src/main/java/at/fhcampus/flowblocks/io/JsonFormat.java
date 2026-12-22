package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.DataSink;
import at.fhcampus.flowblocks.core.DataSource;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.WorkflowJson;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** JSON files: an array of objects (or a single object, read as a list of one). */
public final class JsonFormat {

    private JsonFormat() {
    }

    public static final class Source implements DataSource {
        @Override
        public String scheme() {
            return "json";
        }

        @Override
        public List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) throws Exception {
            Path file = ctx.resolvePath(location);
            if (!Files.exists(file)) {
                throw new NoSuchFileException(file.toString(), null, "JSON file not found");
            }
            JsonNode node = WorkflowJson.MAPPER.readTree(file.toFile());
            TypeReference<Map<String, Object>> map = new TypeReference<>() { };
            List<Map<String, Object>> out = new ArrayList<>();
            if (node.isArray()) {
                for (JsonNode n : node) {
                    if (!n.isObject()) throw new IllegalArgumentException(file.getFileName() + ": array must contain objects");
                    out.add(new java.util.LinkedHashMap<>(WorkflowJson.MAPPER.convertValue(n, map)));
                }
            } else if (node.isObject()) {
                out.add(new java.util.LinkedHashMap<>(WorkflowJson.MAPPER.convertValue(node, map)));
            } else {
                throw new IllegalArgumentException(file.getFileName() + ": expected an array of objects");
            }
            return out;
        }
    }

    public static final class Sink implements DataSink {
        @Override
        public String scheme() {
            return "json";
        }

        @Override
        public int write(String location, Map<String, String> options, Object value, StepContext ctx) throws Exception {
            Path file = ctx.resolvePath(location);
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            WorkflowJson.MAPPER.writeValue(file.toFile(), value);
            return value instanceof Collection<?> c ? c.size() : 1;
        }
    }
}
