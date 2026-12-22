package at.fhcampus.flowblocks.expr;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Locale;

/** Type coercion and operators. Numbers are BigDecimal so money sums stay exact (0.10 + 0.20 = 0.30). */
final class Values {

    private Values() {
    }

    static BigDecimal number(Object v, int pos) {
        BigDecimal n = tryNumber(v);
        if (n == null) {
            throw new ExpressionException("'" + v + "' is not a number", pos);
        }
        return n;
    }

    static BigDecimal tryNumber(Object v) {
        if (v instanceof BigDecimal b) return b;
        if (v instanceof Integer || v instanceof Long || v instanceof Short) return BigDecimal.valueOf(((Number) v).longValue());
        if (v instanceof Number n) return new BigDecimal(n.toString());
        if (v instanceof String s && !s.isBlank()) {
            try {
                return new BigDecimal(s.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    static String text(Object v) {
        if (v == null) return "";
        if (v instanceof BigDecimal b) return b.stripTrailingZeros().scale() <= 0 ? b.toBigInteger().toString() : b.toPlainString();
        if (v instanceof Collection<?> c) return String.valueOf(c.size());
        return v.toString();
    }

    static LocalDate date(Object v, int pos) {
        if (v instanceof LocalDate d) return d;
        try {
            return LocalDate.parse(text(v).trim());
        } catch (DateTimeParseException e) {
            throw new ExpressionException("'" + v + "' is not a date (expected YYYY-MM-DD)", pos);
        }
    }

    static boolean equal(Object a, Object b) {
        BigDecimal x = tryNumber(a), y = tryNumber(b);
        if (x != null && y != null) return x.compareTo(y) == 0;
        if (a instanceof Boolean || b instanceof Boolean) return text(a).equalsIgnoreCase(text(b));
        return text(a).equals(text(b));
    }

    static int compare(Object a, Object b, int pos) {
        if (a instanceof Collection<?> c) a = c.size();
        if (b instanceof Collection<?> c) b = c.size();
        BigDecimal x = tryNumber(a), y = tryNumber(b);
        if (x != null && y != null) return x.compareTo(y);
        if (a == null || b == null) throw new ExpressionException("cannot compare empty value", pos);
        return text(a).compareTo(text(b)); // ISO dates compare correctly as text
    }

    static Object add(Object a, Object b, int pos) {
        BigDecimal x = tryNumber(a), y = tryNumber(b);
        if (x != null && y != null) return x.add(y);
        if (a instanceof String || b instanceof String) return text(a) + text(b);
        throw new ExpressionException("cannot add '" + a + "' and '" + b + "'", pos);
    }

    static Object arithmetic(char op, Object a, Object b, int pos) {
        BigDecimal x = number(a, pos), y = number(b, pos);
        return switch (op) {
            case '-' -> x.subtract(y);
            case '*' -> x.multiply(y);
            case '/', '%' -> {
                if (y.signum() == 0) throw new ExpressionException("division by zero", pos);
                yield op == '/' ? x.divide(y, MathContext.DECIMAL64) : x.remainder(y);
            }
            default -> throw new ExpressionException("unknown operator " + op, pos);
        };
    }

    static long daysBetween(Object from, Object to, int pos) {
        return ChronoUnit.DAYS.between(date(from, pos), date(to, pos));
    }

    static BigDecimal round(Object v, Object digits, int pos) {
        return number(v, pos).setScale(digits == null ? 0 : number(digits, pos).intValue(), RoundingMode.HALF_UP);
    }

    static String lower(Object v) {
        return text(v).toLowerCase(Locale.ROOT);
    }
}
