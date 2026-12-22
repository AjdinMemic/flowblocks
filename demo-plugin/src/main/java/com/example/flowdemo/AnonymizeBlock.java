package com.example.flowdemo;

import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.annotation.Execute;
import at.fhcampus.flowblocks.core.annotation.FlowBlock;
import at.fhcampus.flowblocks.core.annotation.Param;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** GDPR helper: replaces personal fields by a short, stable pseudonym (same input -> same pseudonym). */
@FlowBlock(type = "privacy.anonymize", label = "anonymize {fields} in {list}", category = "privacy",
        summary = "Replaces personal data (e.g. name, email) with a stable pseudonym, so data can be analysed without revealing people.",
        tags = {"anonymize", "pseudonym", "privacy", "gdpr", "dsgvo", "hide", "mask"},
        example = "{name: Anna Huber} -> {name: anon-3f2a91}", next = {"report.markdown", "data.write"})
public final class AnonymizeBlock {

    @Param(help = "list with the records", role = ParamRole.UPDATES)
    String list = "records";

    @Param(help = "fields to replace, e.g. name, email", required = true)
    List<String> fields;

    @Execute
    void run(StepContext ctx) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : ctx.records(list)) {
            Map<String, Object> copy = new LinkedHashMap<>(r);
            for (String f : fields) {
                if (copy.get(f) != null) {
                    byte[] hash = sha.digest(String.valueOf(copy.get(f)).getBytes(StandardCharsets.UTF_8));
                    copy.put(f, "anon-" + HexFormat.of().formatHex(hash).substring(0, 6));
                }
            }
            out.add(copy);
        }
        ctx.set(list, out);
        ctx.log("anonymized " + String.join(", ", fields) + " in " + out.size() + " record(s)");
    }
}
