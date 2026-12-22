package at.fhcampus.flowblocks.blocks.data;

import at.fhcampus.flowblocks.core.Block;
import at.fhcampus.flowblocks.core.BlockSpec;
import at.fhcampus.flowblocks.core.ParamRole;
import at.fhcampus.flowblocks.core.ParamSpec;
import at.fhcampus.flowblocks.core.StepContext;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ReadCsvBlock implements Block {

    private static final BlockSpec SPEC = BlockSpec.of("csv.read", "read CSV {file} into {into}", "data",
            "Reads a CSV file with a header row. Each row becomes a record (field -> value).",
            ParamSpec.text("file", true, null, "path, relative to the working directory"),
            ParamSpec.text("into", false, "records", "variable that receives the records").as(ParamRole.WRITES),
            ParamSpec.text("delimiter", false, ",", "column separator"))
            .withDoc("Loads a CSV file. The first row names the columns; every other row becomes one record. Usually the first block of a data workflow.",
                    List.of("read", "load", "import", "open", "csv", "file", "input", "table", "start"),
                    "name,email / Anna,a@x.at -> [{name: Anna, email: a@x.at}]",
                    List.of("records.normalize", "records.validate", "records.filter"));

    @Override
    public BlockSpec spec() {
        return SPEC;
    }

    @Override
    public void execute(StepContext ctx) throws Exception {
        Path file = ctx.resolvePath(ctx.text("file"));
        if (!Files.exists(file)) {
            throw new java.nio.file.NoSuchFileException(file.toString(), null, "CSV file not found");
        }
        String delimiter = ctx.text("delimiter");
        char sep = delimiter == null || delimiter.isEmpty() ? ',' : delimiter.charAt(0);

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        List<Map<String, Object>> records = new ArrayList<>();
        List<String> header = null;
        for (int lineNo = 1; lineNo <= lines.size(); lineNo++) {
            String line = lines.get(lineNo - 1);
            if (line.isBlank()) {
                continue;
            }
            List<String> cells = parseLine(line, sep);
            if (header == null) {
                header = cells.stream().map(h -> h.trim().replace("\uFEFF", "")).toList();
                continue;
            }
            if (cells.size() > header.size()) {
                throw new IllegalArgumentException(file.getFileName() + " line " + lineNo + ": " + cells.size()
                        + " columns, header has " + header.size());
            }
            Map<String, Object> record = new LinkedHashMap<>();
            for (int i = 0; i < header.size(); i++) {
                record.put(header.get(i), i < cells.size() ? cells.get(i) : "");
            }
            records.add(record);
        }
        ctx.set(ctx.text("into"), records);
        ctx.log("read " + records.size() + " records from " + file.getFileName());
    }

    /** Minimal RFC-4180 parser: quoted fields, escaped quotes (""). */
    static List<String> parseLine(String line, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == sep) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }
}
