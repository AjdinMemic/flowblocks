package com.example.flowdemo;

import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.core.annotation.Execute;
import at.fhcampus.flowblocks.core.annotation.FlowBlock;
import at.fhcampus.flowblocks.core.annotation.Param;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Writes a list as a Markdown table, e.g. for a wiki page or a GitHub issue. */
@FlowBlock(type = "report.markdown", label = "write {list} as Markdown report {title} to {file}", category = "privacy",
        summary = "Writes a list as a readable Markdown table (for a wiki, a GitHub issue or an e-mail).",
        tags = {"report", "markdown", "table", "wiki", "document", "summary"},
        example = "records -> out/report.md with a table", next = {}, sideEffects = true)
public final class MarkdownReportBlock {

    @Param(help = "list to show", role = ParamRole.READS)
    String list = "records";

    @Param(help = "headline of the report")
    String title = "Report";

    @Param(help = "target file", required = true)
    String file;

    @Execute
    void run(StepContext ctx) throws Exception {
        List<Map<String, Object>> rows = ctx.records(list);
        Set<String> cols = new LinkedHashSet<>();
        rows.forEach(r -> cols.addAll(r.keySet()));
        StringBuilder md = new StringBuilder("# ").append(title).append("\n\n")
                .append(rows.size()).append(" record(s), created ").append(ctx.today()).append("\n\n");
        md.append("| ").append(String.join(" | ", cols)).append(" |\n");
        md.append("|").append(" --- |".repeat(cols.size())).append("\n");
        for (Map<String, Object> r : rows) {
            md.append("| ");
            for (String c : cols) md.append(cell(r.get(c))).append(" | ");
            md.append("\n");
        }
        Path target = ctx.resolvePath(file);

        if (target.getParent() != null) Files.createDirectories(target.getParent());
        Files.writeString(target, md.toString(), StandardCharsets.UTF_8);
        ctx.log("Markdown report with " + rows.size() + " row(s) written to " + file);
    }

    /** Nested lists (e.g. the 'items' of a group) are summarised, '|' is escaped. */
    private static String cell(Object v) {
        if (v == null) return "";
        if (v instanceof java.util.Collection<?> c) return "[" + c.size() + " items]";
        return String.valueOf(v).replace("|", "\\|");
    }
}
