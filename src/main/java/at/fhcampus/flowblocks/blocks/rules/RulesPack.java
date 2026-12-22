package at.fhcampus.flowblocks.blocks.rules;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockPack;

import java.util.List;

/** Rule-based blocks: decision rules, computed fields and conditional splitting. */
public final class RulesPack implements BlockPack {

    @Override
    public String name() {
        return "rules";
    }

    @Override
    public List<Block> blocks() {
        return List.of(new ApplyRulesBlock(), new ComputeFieldBlock(), new WhereBlock());
    }
}
