package at.fhcampus.flowblocks.blocks.core;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.StepDefinition;

import java.util.ArrayList;
import java.util.List;

/**
 * Branching: picks one of several paths. Holds {@code decide.when} branches (checked top to bottom, the first
 * true one runs) and optionally one {@code decide.otherwise} branch at the end.
 * If nothing matches and there is no otherwise, {@code noMatch} decides: continue (logged) or fail.
 */
public final class DecideBlock implements Block {

    public static final String TYPE = "decide";

    private static final BlockSpec SPEC = BlockSpec.container(TYPE, "decide, if no branch matches: {noMatch}", "control",
            "Chooses one of several paths. Put 'when' branches inside (checked top to bottom, the first true one runs) and optionally an 'otherwise' branch at the end.",
            ParamSpec.choice("noMatch", "continue", List.of("continue", "fail"), "what happens when no branch matches and there is no otherwise"))
            .withDoc("Chooses one of several paths, like a switch. Each 'when' branch has a condition on the run variables; the first true branch runs, the others are skipped. Without an 'otherwise' branch, 'if no branch matches' decides whether the run continues or fails.",
                    List.of("decide", "branch", "branches", "switch", "path", "choose", "case", "else", "otherwise", "if", "route"),
                    "dunnings == 0 -> log | dunnings > reviewLimit -> review | otherwise -> send letters",
                    List.of("decide.when", "decide.otherwise"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        List<StepDefinition> branches = ctx.children();
        for (int i = 0; i < branches.size(); i++) {
            StepDefinition branch = branches.get(i);
            if (!branch.active()) {
                continue;
            }
            boolean otherwise = DecideOtherwiseBlock.TYPE.equals(branch.type());
            if (otherwise || Conditions.test(ctx, String.valueOf(branch.params().get("condition")),
                    "branch '" + branch.id() + "'")) {
                ctx.log("branch '" + branch.id() + "' chosen" + (otherwise ? " (otherwise)" : ""));
                ctx.runSteps(List.of(branch));
                return;
            }
        }
        if ("fail".equals(ctx.text("noMatch"))) {
            throw new IllegalStateException("no branch matched and there is no 'otherwise' branch");
        }
        ctx.log("no branch matched, continuing");
    }

    @Override
    public List<String> validateStep(StepDefinition step, String parentType) {
        List<String> problems = new ArrayList<>();
        List<StepDefinition> children = step.children();
        if (children.isEmpty()) {
            problems.add("add at least one 'when' branch");
        }
        int otherwise = 0;
        for (int i = 0; i < children.size(); i++) {
            String type = children.get(i).type();
            if (DecideOtherwiseBlock.TYPE.equals(type)) {
                otherwise++;
                if (i != children.size() - 1) {
                    problems.add("'otherwise' must be the last branch, otherwise the branches below it can never run");
                }
            } else if (!DecideWhenBlock.TYPE.equals(type)) {
                problems.add("'" + children.get(i).id() + "' is not a branch: only 'when' and 'otherwise' may be placed directly inside decide");
            }
        }
        if (otherwise > 1) {
            problems.add("only one 'otherwise' branch is allowed");
        }
        return problems;
    }
}
