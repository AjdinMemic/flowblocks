package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.nio.file.Files;
import java.nio.file.Path;

public final class WriteJsonBlock implements Block {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private static final BlockSpec SPEC = BlockSpec.of("json.write", "write {list} to JSON {file}", "data",
            "Writes a variable (usually a list of records) as JSON file. Creates missing folders.",
            ParamSpec.text("list", false, "records", "variable to write").as(ParamRole.READS),
            ParamSpec.text("file", true, null, "target path, relative to the working directory"))
            .withDoc("Saves a variable, usually the list of records, as a JSON file. Missing folders are created. Usually the last block of a data workflow.",
                    List.of("write", "save", "export", "output", "store", "json", "file", "result", "end"),
                    "records -> out/clean.json",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public boolean hasSideEffects() {
        return true;
    }

    @Override
    public void execute(StepContext ctx) throws Exception {
        String var = ctx.text("list");
        Object value = ctx.get(var);
        if (value == null) {
            throw new IllegalStateException("variable '" + var + "' does not exist");
        }
        Path file = ctx.resolvePath(ctx.text("file"));
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        MAPPER.writeValue(file.toFile(), value);
        int count = value instanceof java.util.Collection<?> c ? c.size() : 1;
        ctx.log("wrote " + count + " item(s) to " + file.getFileName());
    }
}
