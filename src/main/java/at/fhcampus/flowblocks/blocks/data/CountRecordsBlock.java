package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.annotation.Execute;
import at.fhcampus.flowblocks.core.annotation.FlowBlock;
import at.fhcampus.flowblocks.core.annotation.Param;

/** Written with annotations: the short way to define a block (compare with RemoveDuplicatesBlock). */
@FlowBlock(type = "records.count", label = "count {list} into {into}", category = "data",
        summary = "Counts the records of a list and stores the number, e.g. to use it in a condition or a log message.",
        tags = {"count", "number", "how many", "size", "total"},
        example = "[a, b, c] -> 3", next = {"log", "decide"})
public final class CountRecordsBlock {

    @Param(help = "list to count", role = ParamRole.READS)
    String list = "records";

    @Param(help = "variable for the number", role = ParamRole.WRITES)
    String into = "count";

    @Execute
    void run(StepContext ctx) {
        int n = ctx.records(list).size();
        ctx.set(into, n);
        ctx.log(list + " has " + n + " record(s)");
    }
}
