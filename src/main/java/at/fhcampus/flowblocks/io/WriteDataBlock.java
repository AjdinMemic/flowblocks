package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.List;

/** Generic writer: the location's scheme picks the DataSink (Strategy). */
public final class WriteDataBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("data.write", "write {list} to {target}", "data",
            "Writes a variable to any target: csv:out/x.csv, json:out/x.json, memory:name.",
            ParamSpec.text("list", false, "records", "variable to write").as(ParamRole.READS),
            ParamSpec.text("target", true, null, "where to write, e.g. json:out/result.json"))
            .withDoc("Writes a list of records to a file or another target. The prefix chooses the format: csv:, json: or memory: (kept in the server for other workflows).",
                    List.of("write", "save", "export", "output", "target", "sink", "csv", "json", "memory", "file"),
                    "records -> csv:out/clean.csv",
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
        int n = ctx.writeData(ctx.text("target"), value);
        ctx.log("wrote " + n + " item(s) to " + ctx.text("target"));
    }
}
