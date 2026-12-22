package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;
import java.util.Map;

/** Generic reader: the location's scheme picks the DataSource (Strategy). */
public final class ReadDataBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("data.read", "read {source} into {into}", "data",
            "Reads records from any source: csv:file.csv, json:file.json, memory:name (or just a file name with extension).",
            ParamSpec.text("source", true, null, "where to read from, e.g. csv:examples/open-items.csv"),
            ParamSpec.text("into", false, "records", "variable for the records").as(ParamRole.WRITES))
            .withDoc("Reads records from a file or another source. The prefix chooses the format: csv:, json: or memory: (data kept in the server). Options after '?', e.g. csv:items.csv?delimiter=;",
                    List.of("read", "load", "import", "source", "input", "csv", "json", "memory", "file"),
                    "csv:examples/open-items.csv -> 10 records",
                    List.of("records.compute", "rules.apply", "records.validate"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) throws Exception {
        List<Map<String, Object>> records = ctx.readData(ctx.text("source"));
        ctx.set(ctx.text("into"), records);
        ctx.log("read " + records.size() + " record(s) from " + ctx.text("source"));
    }
}
