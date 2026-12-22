package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.annotation.Execute;
import at.fhcampus.flowblocks.core.annotation.FlowBlock;
import at.fhcampus.flowblocks.core.annotation.Param;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Written with annotations; an enum field becomes a choice parameter. */
@FlowBlock(type = "records.sort", label = "sort {list} by {by} {direction}", category = "data",
        summary = "Sorts a list by a field. Numbers are compared as numbers, everything else as text.",
        tags = {"sort", "order", "rank", "ascending", "descending", "top"},
        example = "by amount descending -> biggest amount first", next = {"json.write", "data.write"})
public final class SortRecordsBlock {

    enum Direction { ascending, descending }

    @Param(help = "list to sort", role = ParamRole.UPDATES)
    String list = "records";

    @Param(help = "field to sort by", required = true)
    String by;

    @Param(help = "order")
    Direction direction = Direction.ascending;

    @Execute
    void run(StepContext ctx) {
        List<Map<String, Object>> sorted = new ArrayList<>(ctx.records(list));
        Comparator<Map<String, Object>> cmp = (a, b) -> compare(a.get(by), b.get(by));
        sorted.sort(direction == Direction.descending ? cmp.reversed() : cmp);
        ctx.set(list, sorted);
        ctx.log("sorted " + sorted.size() + " record(s) by " + by + " " + direction);
    }

    private static int compare(Object a, Object b) {
        try {
            return new BigDecimal(String.valueOf(a).trim()).compareTo(new BigDecimal(String.valueOf(b).trim()));
        } catch (NumberFormatException e) {
            return String.valueOf(a).compareToIgnoreCase(String.valueOf(b));
        }
    }
}
