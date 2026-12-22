package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.AdviceRule;
import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.Hint;
import at.fhcampus.flowblocks.definition.StepDefinition;
import at.fhcampus.flowblocks.core.BlockPack;

import java.util.List;

/** Control flow, variables and debugging blocks. */
public final class CorePack implements BlockPack {

    @Override
    public String name() {
        return "core";
    }

    @Override
    public List<Block> blocks() {
        return List.of(new RepeatBlock(), new RepeatUntilBlock(), new IfBlock(),
                new DecideBlock(), new DecideWhenBlock(), new DecideOtherwiseBlock(), new WaitBlock(),
                new SetVariableBlock(), new ChangeVariableBlock(), new LogBlock(), new EmitEventBlock(), new FailBlock());
    }

    /** Makes the "no branch matches" case visible while editing, not only when it happens at runtime. */
    @Override
    public List<AdviceRule> adviceRules() {
        return List.of((def, registry) -> {
            List<Hint> hints = new java.util.ArrayList<>();
            collect(def.steps(), hints);
            return hints;
        });
    }

    private static void collect(List<StepDefinition> steps, List<Hint> hints) {
        for (StepDefinition s : steps) {
            if (DecideBlock.TYPE.equals(s.type()) && s.active()) {
                boolean hasOtherwise = s.children().stream().anyMatch(c -> DecideOtherwiseBlock.TYPE.equals(c.type()));
                boolean fail = "fail".equals(String.valueOf(s.params().get("noMatch")));
                if (!hasOtherwise) {
                    hints.add(Hint.info(s.id(), fail
                            ? "If no branch matches, the run fails here."
                            : "If no branch matches, nothing happens and the run continues. Add an 'otherwise' branch or set 'if no branch matches' to fail.", null));
                }
            }
            collect(s.children(), hints);
        }
    }
}
