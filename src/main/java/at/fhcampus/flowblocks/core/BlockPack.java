package at.fhcampus.flowblocks.core;

import java.util.List;

/**
 * A plugin whose main purpose is a bundle of blocks. Kept for readability and compatibility: a BlockPack
 * is a {@link FlowPlugin} that must provide blocks.
 */
public interface BlockPack extends FlowPlugin {

    @Override
    List<Block> blocks();
}
