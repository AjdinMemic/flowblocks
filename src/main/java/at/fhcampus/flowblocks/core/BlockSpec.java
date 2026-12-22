package at.fhcampus.flowblocks.core;

import java.util.List;
import java.util.Optional;

/**
 * Metadata of a block type: everything the UI needs to draw it and the validator needs to check it.
 *
 * @param type      unique id used in workflow definitions, e.g. "csv.read"
 * @param label     Scratch-style sentence with inline parameters, e.g. "read CSV {file} into {into}"
 * @param category  palette group, e.g. "data", "control"
 * @param container true for C-shaped blocks that hold child steps (repeat, if)
 * @param doc       optional beginner documentation for the assistant
 */
public record BlockSpec(String type, String label, String category, String description,
                        List<ParamSpec> params, boolean container, BlockDoc doc) {

    public BlockSpec {
        params = params == null ? List.of() : List.copyOf(params);
    }

    public static BlockSpec of(String type, String label, String category, String description, ParamSpec... params) {
        return new BlockSpec(type, label, category, description, List.of(params), false, null);
    }

    public static BlockSpec container(String type, String label, String category, String description, ParamSpec... params) {
        return new BlockSpec(type, label, category, description, List.of(params), true, null);
    }

    /** Adds assistant documentation (summary, tags, example, typical next blocks). */
    public BlockSpec withDoc(String summary, List<String> tags, String example, List<String> next) {
        return new BlockSpec(type, label, category, description, params, container,
                new BlockDoc(summary, tags, example, next));
    }

    public Optional<ParamSpec> param(String name) {
        return params.stream().filter(p -> p.name().equals(name)).findFirst();
    }
}
