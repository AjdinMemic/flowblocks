package at.fhcampus.flowblocks.blocks;

import java.util.Collection;
import java.util.List;

/** Shared comparison logic for "if" and "filter" blocks. Collections compare by size. */
public final class Condition {

    public static final List<String> OPERATORS =
            List.of("=", "!=", ">", "<", ">=", "<=", "contains", "is empty", "is not empty");

    private Condition() {
    }

    public static boolean test(Object left, String operator, String right) {
        if (left instanceof Collection<?> c) {
            left = c.size();
        }
        String l = left == null ? "" : normalize(left);
        String r = right == null ? "" : right.trim();
        return switch (operator) {
            case "is empty" -> l.isEmpty() || l.equals("0") && left instanceof Number;
            case "is not empty" -> !(l.isEmpty() || l.equals("0") && left instanceof Number);
            case "contains" -> l.toLowerCase().contains(r.toLowerCase());
            case "=" -> compare(l, r) == 0;
            case "!=" -> compare(l, r) != 0;
            case ">" -> compare(l, r) > 0;
            case "<" -> compare(l, r) < 0;
            case ">=" -> compare(l, r) >= 0;
            case "<=" -> compare(l, r) <= 0;
            default -> throw new IllegalArgumentException("unknown operator '" + operator + "'");
        };
    }

    private static String normalize(Object v) {
        if (v instanceof Double d && d == Math.rint(d) && !Double.isInfinite(d)) {
            return String.valueOf(d.longValue());
        }
        return v.toString().trim();
    }

    /** Numeric comparison if both sides are numbers, otherwise case-insensitive text comparison. */
    private static int compare(String l, String r) {
        try {
            return Double.compare(Double.parseDouble(l), Double.parseDouble(r));
        } catch (NumberFormatException e) {
            return l.compareToIgnoreCase(r);
        }
    }
}
