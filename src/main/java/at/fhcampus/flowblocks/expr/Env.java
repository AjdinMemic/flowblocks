package at.fhcampus.flowblocks.expr;

import java.time.LocalDate;
import java.util.Map;

/**
 * What an expression can see: the fields of the current record (or the run variables) and today's date.
 * Unknown names are an error (catches typos like "amout"), not silently null.
 *
 * @param noun "field" for records, "variable" for run variables; used in error messages
 */
public record Env(Map<String, Object> fields, LocalDate today, String noun) {

    public Env(Map<String, Object> fields, LocalDate today) {
        this(fields, today, "field");
    }

    public static Env ofVariables(Map<String, Object> variables, LocalDate today) {
        return new Env(variables, today, "variable");
    }

    public Object field(String name, int position) {
        if (!fields.containsKey(name)) {
            throw new ExpressionException("unknown " + noun + " '" + name + "' (available: "
                    + String.join(", ", new java.util.TreeSet<>(fields.keySet())) + ")", position);
        }
        return fields.get(name);
    }
}
