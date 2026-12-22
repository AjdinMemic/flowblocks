package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Choreography: announces that something happened. The workflow does not know who reacts; every saved
 * workflow with a matching trigger ("on": name) starts and receives the payload variables.
 */
public final class EmitEventBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("emit", "emit event {name} with {payload}", "control",
            "Publishes an event. Saved workflows whose trigger listens to this name start automatically and get the payload variables.",
            ParamSpec.text("name", true, null, "event name, e.g. dunning.finished"),
            ParamSpec.list("payload", false, "", "variables to send along, e.g. dunnings, runDate"))
            .withDoc("Announces that something happened, e.g. dunning.finished. Other workflows that have a trigger for this event start on their own and receive the listed variables. The sender does not need to know them (choreography).",
                    List.of("emit", "event", "publish", "notify", "signal", "trigger", "announce", "send", "choreography"),
                    "emit dunning.finished with dunnings -> workflow 'collection-handover' starts with variable dunnings",
                    List.of());

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public boolean hasSideEffects() {
        return true; // other workflows would start: skipped in a dry run
    }

    @Override
    public void execute(StepContext ctx) {
        Map<String, Object> payload = new LinkedHashMap<>();
        for (String var : ctx.list("payload")) {
            Object v = ctx.get(var);
            if (v == null) {
                throw new IllegalStateException("payload variable '" + var + "' does not exist");
            }
            payload.put(var, v);
        }
        ctx.emit(ctx.text("name"), payload);
        ctx.log("emitted '" + ctx.text("name") + "'" + (payload.isEmpty() ? "" : " with " + payload.keySet()));
    }
}
