package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.DataSink;
import at.fhcampus.flowblocks.core.DataSource;
import at.fhcampus.flowblocks.core.FlowPlugin;

import java.util.List;

/**
 * The input/output plane: data sources and sinks for csv, json and memory, plus the generic blocks
 * data.read / data.write that use them. Another team adds e.g. "http:" or "db:" by contributing a
 * DataSource/DataSink in its own plugin; no block needs to change.
 */
public final class IoPlugin implements FlowPlugin {

    private final MemoryStore memory = new MemoryStore();

    @Override
    public String name() {
        return "io";
    }

    @Override
    public List<Block> blocks() {
        return List.of(new ReadDataBlock(), new WriteDataBlock(), new DeleteFileBlock());
    }

    @Override
    public List<DataSource> sources() {
        return List.of(new CsvFormat.Source(), new JsonFormat.Source(), memory.source());
    }

    @Override
    public List<DataSink> sinks() {
        return List.of(new CsvFormat.Sink(), new JsonFormat.Sink(), memory.sink());
    }
}
