package at.fhcampus.flowblocks.definition;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * A user-defined block ("My Block") made of existing blocks, like Scratch's custom blocks or
 * Easy Rules' composite rules. Inner steps can use {@code ${param:name}} for the block's parameters.
 *
 * <pre>
 * { "type": "my.clean-emails", "label": "clean emails in {list}",
 *   "params": [ { "name": "list", "defaultValue": "records" } ],
 *   "steps":  [ { "id": "n", "type": "records.normalize", "params": { "list": "${param:list}", ... } } ] }
 * </pre>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CustomBlockDefinition(String type, String label, String description,
                                    List<Param> params, List<StepDefinition> steps) {

    public record Param(String name, String defaultValue, String help) {
    }

    public CustomBlockDefinition {
        params = params == null ? List.of() : List.copyOf(params);
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}
