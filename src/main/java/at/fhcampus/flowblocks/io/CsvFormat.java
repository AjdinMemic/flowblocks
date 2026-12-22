package at.fhcampus.flowblocks.io;

import at.fhcampus.flowblocks.core.DataSink;
import at.fhcampus.flowblocks.core.DataSource;
import at.fhcampus.flowblocks.core.StepContext;
import at.fhcampus.flowblocks.definition.WorkflowJson;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** CSV with a header row. Option: delimiter (default ','). */
public final class CsvFormat {

    private CsvFormat() {
    }

    static char delimiter(Map<String, String> options) {
        String d = options.getOrDefault("delimiter", ",");
        return d.isEmpty() ? ',' : d.charAt(0);
    }

    public static final class Source implements DataSource {
        @Override
        public String scheme() {
            return "csv";
        }

        @Override
        public List<Map<String, Object>> read(String location, Map<String, String> options, StepContext ctx) throws Exception {
            Path file = ctx.resolvePath(location);
            if (!Files.exists(file)) {
                throw new NoSuchFileException(file.toString(), null, "CSV file not found");
            }
            char sep = delimiter(options);
            List<Map<String, Object>> records = new ArrayList<>();
            List<String> header = null;
            int lineNo = 0;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                lineNo++;
                if (line.isBlank()) continue;
                List<String> cells = parseLine(line, sep);
                if (header == null) {
                    header = cells.stream().map(h -> h.trim().replace("\uFEFF", "")).toList();
                    continue;
                }
                if (cells.size() > header.size()) {
                    throw new IllegalArgumentException(file.getFileName() + " line " + lineNo + ": " + cells.size()
                            + " columns, header has " + header.size());
                }
                Map<String, Object> r = new LinkedHashMap<>();
                for (int i = 0; i < header.size(); i++) r.put(header.get(i), i < cells.size() ? cells.get(i) : "");
                records.add(r);
            }
            return records;
        }
    }

    public static final class Sink implements DataSink {
        @Override
        public String scheme() {
            return "csv";
        }

        @Override
        public int write(String location, Map<String, String> options, Object value, StepContext ctx) throws Exception {
            if (!(value instanceof List<?> list)) {
                throw new IllegalArgumentException("CSV can only store a list of records");
            }
            char sep = delimiter(options);
            Set<String> header = new LinkedHashSet<>();
            for (Object row : list) {
                if (row instanceof Map<?, ?> m) m.keySet().forEach(k -> header.add(String.valueOf(k)));
            }
            StringBuilder sb = new StringBuilder();
            sb.append(String.join(String.valueOf(sep), header.stream().map(h -> quote(h, sep)).toList())).append('\n');
            for (Object row : list) {
                Map<?, ?> m = row instanceof Map<?, ?> x ? x : Map.of();
                List<String> cells = new ArrayList<>();
                for (String h : header) {
                    Object v = m.get(h);
                    String s = v == null ? "" : v instanceof Collection<?> || v instanceof Map<?, ?>
                            ? WorkflowJson.MAPPER.writer().without(com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT).writeValueAsString(v) : String.valueOf(v);
                    cells.add(quote(s, sep));
                }
                sb.append(String.join(String.valueOf(sep), cells)).append('\n');
            }
            Path file = ctx.resolvePath(location);
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
            return list.size();
        }

        private static String quote(String s, char sep) {
            if (s.indexOf(sep) >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0) {
                return '"' + s.replace("\"", "\"\"") + '"';
            }
            return s;
        }
    }

    /** RFC-4180 style: quoted fields, escaped quotes (""). */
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
