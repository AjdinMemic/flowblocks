package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.blocks.core.CorePack;
import at.fhcampus.flowblocks.blocks.data.DataPack;
import at.fhcampus.flowblocks.blocks.dunning.DunningPack;
import at.fhcampus.flowblocks.blocks.rules.RulesPack;
import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockRegistry;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared helpers + a custom block that shows how a team extends the engine. */
public final class TestSupport {

    private TestSupport() {
    }

    /** Custom block, registered in tests only: appends its "value" to the list variable "trace". */
    public static final class RecordBlock implements Block {
        @Override
        public BlockSpec spec() {
            return BlockSpec.of("test.record", "record {value}", "test", "appends value to 'trace'",
                    ParamSpec.text("value", true, null, "value to record"));
        }

        @Override
        @SuppressWarnings("unchecked")
        public void execute(StepContext ctx) {
            List<String> trace = (List<String>) ctx.get("trace");
            if (trace == null) {
                trace = new ArrayList<>();
                ctx.set("trace", trace);
            }
            trace.add(ctx.text("value"));
        }
    }

    public static BlockRegistry registry() {
        return new BlockRegistry().registerPack(new CorePack()).registerPack(new DataPack()).registerPack(new RulesPack())
                .registerPack(new DunningPack()).registerPlugin(new at.fhcampus.flowblocks.io.IoPlugin())
                .register(new RecordBlock());
    }

    public static StepDefinition step(String id, String type, Object... keyValues) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            params.put((String) keyValues[i], keyValues[i + 1]);
        }
        return StepDefinition.of(id, type, params);
    }

    public static StepDefinition record(String id, String value) {
        return step(id, "test.record", "value", value);
    }
}
