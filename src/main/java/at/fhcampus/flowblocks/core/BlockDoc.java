package at.fhcampus.flowblocks.core;

import java.util.List;

/**
 * Beginner-facing documentation of a block, used by the assistant.
 *
 * @param summary one or two plain sentences: what the block does and when to use it
 * @param tags    words people might use when looking for this block ("duplicate", "loop", ...)
 * @param example small before/after example, e.g. "[a@x.at, a@x.at] -> [a@x.at]"
 * @param next    block types that usually follow this one
 */
public record BlockDoc(String summary, List<String> tags, String example, List<String> next) {

    public BlockDoc {
        tags = tags == null ? List.of() : List.copyOf(tags);
        next = next == null ? List.of() : List.copyOf(next);
    }
}
