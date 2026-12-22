package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.AdviceRule;
import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockPack;

import java.util.List;

/** Blocks for record-based data processing (CSV in, JSON out). */
public final class DataPack implements BlockPack {

    @Override
    public String name() {
        return "data";
    }

    @Override
    public List<Block> blocks() {
        return List.of(new ReadCsvBlock(), new ValidateRecordsBlock(), new NormalizeFieldBlock(),
                new RemoveDuplicatesBlock(), new FilterRecordsBlock(), new GroupRecordsBlock(), new WriteJsonBlock(),
                at.fhcampus.flowblocks.core.annotation.AnnotatedBlock.of(CountRecordsBlock.class),
                at.fhcampus.flowblocks.core.annotation.AnnotatedBlock.of(SortRecordsBlock.class));
    }

    @Override
    public List<AdviceRule> adviceRules() {
        return DataAdviceRules.all();
    }
}
