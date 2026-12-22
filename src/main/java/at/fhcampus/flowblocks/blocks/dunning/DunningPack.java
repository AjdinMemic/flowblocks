package at.fhcampus.flowblocks.blocks.dunning;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockPack;

import java.util.List;

/**
 * Showcase domain pack: a simplified dunning run (Mahnlauf). The decision logic (dunning levels,
 * exclusions, charges) is not in Java but in rule blocks of the workflow, so a business user can change it.
 */
public final class DunningPack implements BlockPack {

    @Override
    public String name() {
        return "dunning";
    }

    @Override
    public List<Block> blocks() {
        return List.of(new DunningLettersBlock(), new SendLettersBlock());
    }
}
