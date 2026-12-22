package at.fhcampus.flowblocks.definition;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** JSON (de)serialization of workflow definitions. */
public final class WorkflowJson {

    public static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private WorkflowJson() {
    }

    public static WorkflowDefinition parse(String json) {
        try {
            return MAPPER.readValue(json, WorkflowDefinition.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("Workflow JSON could not be parsed: " + e.getOriginalMessage(), e);
        }
    }

    public static WorkflowDefinition read(Path file) throws IOException {
        return parse(Files.readString(file));
    }

    public static String write(WorkflowDefinition definition) {
        try {
            return MAPPER.writeValueAsString(definition);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
