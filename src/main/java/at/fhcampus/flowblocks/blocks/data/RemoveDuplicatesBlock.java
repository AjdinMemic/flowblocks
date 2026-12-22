package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RemoveDuplicatesBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("records.dedupe", "remove duplicates in {list} by {by}", "data",
            "Keeps the first record for each key. Several key fields: 'name, email'.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.list("by", true, "email", "key field(s)"))
            .withDoc("Removes records that have the same value in the key field(s) and keeps the first one. Values are compared exactly, so normalize the key field first.",
                    List.of("duplicate", "unique", "distinct", "dedupe", "twice", "remove", "same"),
                    "[a@x.at, b@x.at, a@x.at] by email -> [a@x.at, b@x.at]",
                    List.of("json.write", "records.filter"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String listVar = ctx.text("list");
        List<String> keys = ctx.list("by");
        Set<List<Object>> seen = new HashSet<>();
        List<Map<String, Object>> unique = new ArrayList<>();
        List<Map<String, Object>> records = ctx.records(listVar);
        for (Map<String, Object> r : records) {
            List<Object> key = keys.stream().map(k -> (Object) String.valueOf(r.get(k))).toList();
            if (seen.add(key)) {
                unique.add(r);
            }
        }
        ctx.set(listVar, unique);
        ctx.log("removed " + (records.size() - unique.size()) + " duplicate(s), " + unique.size() + " left");
    }
}
