package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class ValidateRecordsBlock implements Block {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final BlockSpec SPEC = BlockSpec.of("records.validate",
            "check {list}: required {required}, emails in {emailFields}, invalid -> {onInvalid}", "data",
            "Checks each record. Invalid records are moved to the 'rejected' variable (with a _reason) or fail the step.",
            ParamSpec.text("list", false, "records", "variable with the records").as(ParamRole.UPDATES),
            ParamSpec.list("required", true, "name, email", "fields that must not be empty"),
            ParamSpec.list("emailFields", false, "", "fields that must look like an e-mail address"),
            ParamSpec.choice("onInvalid", "reject", List.of("reject", "fail"), "what to do with invalid records"),
            ParamSpec.text("rejectedInto", false, "rejected", "variable for rejected records").as(ParamRole.WRITES))
            .withDoc("Checks every record: required fields must be filled, e-mail fields must look like an address. Invalid records are moved to 'rejected' with a reason, or the step fails.",
                    List.of("validate", "check", "verify", "required", "missing", "invalid", "empty", "correct", "email", "quality"),
                    "[{name: Anna}, {name: \"\"}] -> records: [Anna], rejected: [{name: \"\", _reason: missing name}]",
                    List.of("records.dedupe", "json.write", "if"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) {
        String listVar = ctx.text("list");
        List<Map<String, Object>> records = ctx.records(listVar);
        List<String> required = ctx.list("required");
        List<String> emailFields = ctx.list("emailFields");

        List<Map<String, Object>> valid = new ArrayList<>();
        List<Map<String, Object>> rejected = new ArrayList<>();
        for (int i = 0; i < records.size(); i++) {
            Map<String, Object> r = records.get(i);
            String reason = check(r, required, emailFields);
            if (reason == null) {
                valid.add(r);
            } else {
                if ("fail".equals(ctx.text("onInvalid"))) {
                    throw new IllegalArgumentException("record " + (i + 1) + " is invalid: " + reason + " " + r);
                }
                Map<String, Object> copy = new LinkedHashMap<>(r);
                copy.put("_reason", reason);
                copy.put("_index", i + 1);
                rejected.add(copy);
            }
        }
        ctx.set(listVar, valid);
        ctx.set(ctx.text("rejectedInto"), rejected);
        ctx.log(valid.size() + " valid, " + rejected.size() + " rejected");
    }

    private static String check(Map<String, Object> r, List<String> required, List<String> emailFields) {
        for (String field : required) {
            Object v = r.get(field);
            if (v == null || v.toString().isBlank()) {
                return "missing " + field;
            }
        }
        for (String field : emailFields) {
            Object v = r.get(field);
            if (v != null && !v.toString().isBlank() && !EMAIL.matcher(v.toString().trim()).matches()) {
                return "invalid e-mail in " + field;
            }
        }
        return null;
    }
}
