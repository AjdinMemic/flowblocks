package at.fhcampus.flowblocks;

import at.fhcampus.flowblocks.expr.Env;
import at.fhcampus.flowblocks.expr.ExpressionException;
import at.fhcampus.flowblocks.expr.Expressions;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExpressionTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    private static Map<String, Object> record() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("name", "Anna Huber");
        r.put("email", "anna@fhcampus.at");
        r.put("amount", "89.90");          // CSV values are text
        r.put("dueDate", "2026-11-10");
        r.put("block", "");
        return r;
    }

    private static Object eval(String expr) {
        return Expressions.parse(expr).eval(new Env(record(), TODAY));
    }

    private static boolean test(String expr) {
        return Expressions.parse(expr).test(new Env(record(), TODAY));
    }

    @Test
    void comparesNumbersStoredAsText() {
        assertTrue(test("amount > 50"));
        assertTrue(test("amount == 89.9"));
        assertFalse(test("amount < 10"));
    }

    @Test
    void combinesConditionsWithPrecedence() {
        assertTrue(test("amount > 50 and not (block == 'X')"));
        assertTrue(test("amount < 10 or name startsWith 'anna'"));   // text operators ignore case
        assertTrue(test("amount > 100 or amount > 50 and email endsWith '@fhcampus.at'"));
        assertTrue(test("name contains 'HUBER' && !(amount > 1000)"));
    }

    @Test
    void calculatesWithExactDecimals() {
        assertEquals(0, new BigDecimal("0.3").compareTo((BigDecimal) eval("0.1 + 0.2")));
        assertEquals(0, new BigDecimal("94.90").compareTo((BigDecimal) eval("amount + 5")));
        assertEquals(0, new BigDecimal("-7").compareTo((BigDecimal) eval("-(3 + 4)")));
        assertEquals(0, new BigDecimal("14").compareTo((BigDecimal) eval("2 + 3 * 4")));
    }

    @Test
    void dateFunctionsUseTheReferenceDate() {
        assertEquals(0, BigDecimal.valueOf(40).compareTo((BigDecimal) eval("daysSince(dueDate)")));
        assertEquals(0, BigDecimal.valueOf(40).compareTo((BigDecimal) eval("daysBetween(dueDate, '2026-12-20')")));
        assertEquals("2026-12-20", eval("today()"));
        assertTrue(test("dueDate < '2026-12-01'"), "ISO dates compare as text");
    }

    @Test
    void textAndHelperFunctions() {
        assertEquals("ANNA HUBER", eval("upper(name)"));
        assertEquals("Anna Huber <anna@fhcampus.at>", eval("name + ' <' + email + '>'"));
        assertTrue(test("empty(block)"));
        assertEquals(0, new BigDecimal("89.9").compareTo((BigDecimal) eval("round(amount, 1)")));
        assertEquals("big", eval("if(amount > 50, 'big', 'small')"));
        assertEquals(0, BigDecimal.TEN.compareTo((BigDecimal) eval("len(name)")));
    }

    @Test
    void assignmentsSeeEarlierResults() {
        var record = record();
        Expressions.apply(Expressions.parseAssignments("fee = 5; total = amount + fee; level = 2"), record, TODAY);
        assertEquals(0, new BigDecimal("94.90").compareTo((BigDecimal) record.get("total")));
        assertEquals(0, BigDecimal.valueOf(2).compareTo((BigDecimal) record.get("level")));
    }

    @Test
    void syntaxErrorsNameThePosition() {
        var e = assertThrows(ExpressionException.class, () -> Expressions.parse("amount > "));
        assertTrue(e.getMessage().contains("ends too early"), e.getMessage());
        var assign = assertThrows(ExpressionException.class, () -> Expressions.parse("level = 3"));
        assertTrue(assign.getMessage().contains("use == to compare"), assign.getMessage());
        assertEquals(7, assign.position());
        assertThrows(ExpressionException.class, () -> Expressions.parse("name == 'open"));
        assertThrows(ExpressionException.class, () -> Expressions.parseAssignments("level 3"));
    }

    @Test
    void unknownFieldsAndFunctionsAreErrorsNotSilentNulls() {
        var field = assertThrows(ExpressionException.class, () -> eval("amout > 5"));
        assertTrue(field.getMessage().contains("unknown field 'amout'") && field.getMessage().contains("amount"), field.getMessage());
        var fn = assertThrows(ExpressionException.class, () -> Expressions.parse("exec('rm -rf')"));
        assertTrue(fn.getMessage().contains("unknown function 'exec'"), fn.getMessage());
    }

    @Test
    void cannotCallJavaCode() {
        // there is no syntax for method calls or classes: these are simply invalid expressions
        assertThrows(ExpressionException.class, () -> Expressions.parse("System.exit(0)"));
        assertThrows(ExpressionException.class, () -> Expressions.parse("name.getClass()"));
    }

    @Test
    void conditionsMustBeBoolean() {
        var e = assertThrows(ExpressionException.class, () -> test("amount + 1"));
        assertTrue(e.getMessage().contains("must be true or false"));
    }

    @Test
    void arithmeticOnTextIsAClearError() {
        var e = assertThrows(ExpressionException.class, () -> eval("name * 2"));
        assertTrue(e.getMessage().contains("'Anna Huber' is not a number"), e.getMessage());
        assertThrows(ExpressionException.class, () -> eval("amount / 0"));
    }
}
