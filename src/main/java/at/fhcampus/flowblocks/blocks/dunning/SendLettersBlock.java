package at.fhcampus.flowblocks.blocks.dunning;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Simulated output channel. Nothing is really sent; the block logs what it would send.
 * {@code failFirst} makes the "mail server" unreachable for the first attempts, to try out RETRY.
 */
public final class SendLettersBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("dunning.send", "send {list} via {channel}", "dunning",
            "Simulates sending the letters. Partners without e-mail address get a printed letter.",
            ParamSpec.text("list", false, "letters", "letters from 'write dunning letters'").as(ParamRole.READS),
            ParamSpec.choice("channel", "email", List.of("email", "print"), "preferred channel"),
            ParamSpec.number("failFirst", false, 0, "simulate an unreachable mail server for the first N attempts"),
            ParamSpec.text("into", false, "sent", "variable for the send log").as(ParamRole.WRITES))
            .withDoc("Sends the dunning letters (simulated, nothing leaves your computer). With failFirst = 1 the mail server fails once, so you can try RETRY in the block options.",
                    List.of("send", "email", "mail", "print", "post", "deliver", "dunning", "notify"),
                    "4 letters via email  ->  3 by e-mail, 1 printed (no address)",
                    List.of("json.write"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public boolean hasSideEffects() {
        return true;
    }

    @Override
    public void execute(StepContext ctx) throws IOException {
        String channel = ctx.text("channel");
        if ("email".equals(channel) && ctx.attempt() <= ctx.integer("failFirst")) {
            throw new IOException("mail server not reachable (simulated, attempt " + ctx.attempt() + ")");
        }
        List<Map<String, Object>> sent = new ArrayList<>();
        for (Map<String, Object> letter : ctx.records(ctx.text("list"))) {
            ctx.checkCancelled();
            String email = String.valueOf(letter.getOrDefault("email", "")).trim();
            String used = "email".equals(channel) && !email.isEmpty() && !email.equals("null") ? "email" : "print";
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("partner", letter.get("partner"));
            entry.put("title", letter.get("title"));
            entry.put("channel", used);
            entry.put("to", used.equals("email") ? email : String.valueOf(letter.get("name")));
            sent.add(entry);
            ctx.log(letter.get("title") + " to " + entry.get("to") + " via " + used
                    + (used.equals(channel) ? "" : " (no e-mail address)"));
        }
        ctx.set(ctx.text("into"), sent);
    }
}
