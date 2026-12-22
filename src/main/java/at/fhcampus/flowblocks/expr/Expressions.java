package at.fhcampus.flowblocks.expr;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Parser for the FlowBlocks expression language.
 *
 * <pre>
 * condition   amount &gt;= 10 and not (block == 'X')
 * text ops    email endsWith '@fhcampus.at'   name contains 'Huber'   name startsWith 'A'
 * arithmetic  amount * 1.05 + fee              (numbers are exact decimals)
 * functions   daysSince(dueDate)  daysBetween(a, b)  today()  lower(x)  upper(x)  trim(x)
 *             len(x)  round(x, 2)  min(a, b)  max(a, b)  abs(x)  empty(x)  if(cond, a, b)
 * assignments level = 3; fee = 15; total = amount + fee
 * </pre>
 *
 * Grammar (recursive descent, lowest precedence first):
 * <pre>
 * or      := and ( ("or" | "||") and )*
 * and     := not ( ("and" | "&amp;&amp;") not )*
 * not     := ("not" | "!") not | compare
 * compare := sum ( ("==" | "!=" | "&lt;" | "&lt;=" | "&gt;" | "&gt;=" | "contains" | "startsWith" | "endsWith") sum )?
 * sum     := product ( ("+" | "-") product )*
 * product := unary ( ("*" | "/" | "%") unary )*
 * unary   := "-" unary | primary
 * primary := number | string | true | false | field | function "(" args ")" | "(" or ")"
 * </pre>
 */
public final class Expressions {

    public static final Set<String> FUNCTIONS = Set.of("daysSince", "daysBetween", "today", "lower", "upper", "trim",
            "len", "round", "min", "max", "abs", "empty", "if");

    private Expressions() {
    }

    public static Expression parse(String source) {
        Parser p = new Parser(source);
        Expression e = p.or();
        p.expectEnd();
        return e;
    }

    /** Parses {@code a = expr; b = expr}. */
    public static List<Assignment> parseAssignments(String source) {
        Parser p = new Parser(source);
        List<Assignment> out = new ArrayList<>();
        while (!p.atEnd()) {
            Token name = p.next();
            if (name.kind != Kind.IDENT) {
                throw new ExpressionException("expected a field name, got '" + name.text + "'", name.pos);
            }
            p.expect(Kind.ASSIGN, "'=' after '" + name.text + "'");
            int start = p.peek().pos;
            Expression value = p.or();
            int end = p.atEnd() ? source.length() + 1 : p.peek().pos;
            out.add(new Assignment(name.text, value, source.substring(Math.max(0, start - 1), Math.max(start - 1, end - 1)).trim()));
            if (!p.atEnd()) {
                p.expect(Kind.SEMI, "';' between assignments");
            }
        }
        if (out.isEmpty()) {
            throw new ExpressionException("no assignment, write e.g. level = 1", 0);
        }
        return out;
    }

    // ------------------------------------------------------------------ lexer

    enum Kind { NUMBER, STRING, IDENT, OP, LPAREN, RPAREN, COMMA, ASSIGN, SEMI, END }

    record Token(Kind kind, String text, int pos) {
    }

    static List<Token> lex(String s) {
        List<Token> out = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            int pos = i + 1;
            if (Character.isWhitespace(c)) {
                i++;
            } else if (Character.isDigit(c) || (c == '.' && i + 1 < s.length() && Character.isDigit(s.charAt(i + 1)))) {
                int j = i;
                while (j < s.length() && (Character.isDigit(s.charAt(j)) || s.charAt(j) == '.')) j++;
                out.add(new Token(Kind.NUMBER, s.substring(i, j), pos));
                i = j;
            } else if (c == '\'' || c == '"') {
                StringBuilder sb = new StringBuilder();
                int j = i + 1;
                while (j < s.length() && s.charAt(j) != c) {
                    sb.append(s.charAt(j++));
                }
                if (j >= s.length()) throw new ExpressionException("text is not closed, missing " + c, pos);
                out.add(new Token(Kind.STRING, sb.toString(), pos));
                i = j + 1;
            } else if (Character.isLetter(c) || c == '_') {
                int j = i;
                while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_')) j++;
                out.add(new Token(Kind.IDENT, s.substring(i, j), pos));
                i = j;
            } else {
                String two = i + 1 < s.length() ? s.substring(i, i + 2) : "";
                switch (two) {
                    case "==", "!=", "<=", ">=", "&&", "||" -> {
                        out.add(new Token(Kind.OP, two, pos));
                        i += 2;
                        continue;
                    }
                    default -> { }
                }
                switch (c) {
                    case '(' -> out.add(new Token(Kind.LPAREN, "(", pos));
                    case ')' -> out.add(new Token(Kind.RPAREN, ")", pos));
                    case ',' -> out.add(new Token(Kind.COMMA, ",", pos));
                    case ';' -> out.add(new Token(Kind.SEMI, ";", pos));
                    case '=' -> out.add(new Token(Kind.ASSIGN, "=", pos));
                    case '<', '>', '+', '-', '*', '/', '%', '!' -> out.add(new Token(Kind.OP, String.valueOf(c), pos));
                    default -> throw new ExpressionException("unexpected character '" + c + "'", pos);
                }
                i++;
            }
        }
        out.add(new Token(Kind.END, "end", s.length() + 1));
        return out;
    }

    // ------------------------------------------------------------------ parser

    private static final class Parser {
        private final List<Token> tokens;
        private int i;

        Parser(String source) {
            if (source == null || source.isBlank()) {
                throw new ExpressionException("expression is empty", 0);
            }
            this.tokens = lex(source);
        }

        Token peek() { return tokens.get(i); }
        Token next() { return tokens.get(i++); }
        boolean atEnd() { return peek().kind == Kind.END; }

        boolean word(String w) {
            Token t = peek();
            if ((t.kind == Kind.IDENT || t.kind == Kind.OP) && t.text.equals(w)) {
                i++;
                return true;
            }
            return false;
        }

        void expect(Kind kind, String what) {
            Token t = next();
            if (t.kind != kind) throw new ExpressionException("expected " + what + ", got '" + t.text + "'", t.pos);
        }

        void expectEnd() {
            if (!atEnd()) {
                Token t = peek();
                String hint = t.kind == Kind.ASSIGN ? " (use == to compare)" : "";
                throw new ExpressionException("unexpected '" + t.text + "'" + hint, t.pos);
            }
        }

        Expression or() {
            Expression left = and();
            while (word("or") || word("||")) {
                Expression l = left, r = and();
                left = env -> l.test(env) || r.test(env);
            }
            return left;
        }

        Expression and() {
            Expression left = not();
            while (word("and") || word("&&")) {
                Expression l = left, r = not();
                left = env -> l.test(env) && r.test(env);
            }
            return left;
        }

        Expression not() {
            if (word("not") || word("!")) {
                Expression inner = not();
                return env -> !inner.test(env);
            }
            return compare();
        }

        Expression compare() {
            Expression left = sum();
            Token t = peek();
            String op = (t.kind == Kind.OP || t.kind == Kind.IDENT) ? t.text : "";
            int pos = t.pos;
            Expression l = left;
            switch (op) {
                case "==", "!=", "<", "<=", ">", ">=", "contains", "startsWith", "endsWith" -> i++;
                default -> {
                    return left;
                }
            }
            Expression r = sum();
            return switch (op) {
                case "==" -> env -> Values.equal(l.eval(env), r.eval(env));
                case "!=" -> env -> !Values.equal(l.eval(env), r.eval(env));
                case "<" -> env -> Values.compare(l.eval(env), r.eval(env), pos) < 0;
                case "<=" -> env -> Values.compare(l.eval(env), r.eval(env), pos) <= 0;
                case ">" -> env -> Values.compare(l.eval(env), r.eval(env), pos) > 0;
                case ">=" -> env -> Values.compare(l.eval(env), r.eval(env), pos) >= 0;
                case "contains" -> env -> Values.lower(l.eval(env)).contains(Values.lower(r.eval(env)));
                case "startsWith" -> env -> Values.lower(l.eval(env)).startsWith(Values.lower(r.eval(env)));
                default -> env -> Values.lower(l.eval(env)).endsWith(Values.lower(r.eval(env)));
            };
        }

        Expression sum() {
            Expression left = product();
            while (peek().kind == Kind.OP && (peek().text.equals("+") || peek().text.equals("-"))) {
                Token op = next();
                Expression l = left, r = product();
                left = op.text.equals("+") ? env -> Values.add(l.eval(env), r.eval(env), op.pos)
                        : env -> Values.arithmetic('-', l.eval(env), r.eval(env), op.pos);
            }
            return left;
        }

        Expression product() {
            Expression left = unary();
            while (peek().kind == Kind.OP && "*/%".contains(peek().text)) {
                Token op = next();
                Expression l = left, r = unary();
                char c = op.text.charAt(0);
                left = env -> Values.arithmetic(c, l.eval(env), r.eval(env), op.pos);
            }
            return left;
        }

        Expression unary() {
            if (peek().kind == Kind.OP && peek().text.equals("-")) {
                Token op = next();
                Expression inner = unary();
                return env -> Values.number(inner.eval(env), op.pos).negate();
            }
            return primary();
        }

        Expression primary() {
            Token t = next();
            switch (t.kind) {
                case NUMBER -> {
                    try {
                        BigDecimal n = new BigDecimal(t.text);
                        return env -> n;
                    } catch (NumberFormatException e) {
                        throw new ExpressionException("'" + t.text + "' is not a number", t.pos);
                    }
                }
                case STRING -> {
                    String s = t.text;
                    return env -> s;
                }
                case LPAREN -> {
                    Expression inner = or();
                    expect(Kind.RPAREN, "')'");
                    return inner;
                }
                case IDENT -> {
                    if (t.text.equals("true")) return env -> Boolean.TRUE;
                    if (t.text.equals("false")) return env -> Boolean.FALSE;
                    if (peek().kind == Kind.LPAREN) {
                        next();
                        List<Expression> args = new ArrayList<>();
                        if (peek().kind != Kind.RPAREN) {
                            do {
                                args.add(or());
                            } while (peek().kind == Kind.COMMA && next() != null);
                        }
                        expect(Kind.RPAREN, "')' after arguments of " + t.text);
                        return function(t, args);
                    }
                    String name = t.text;
                    int pos = t.pos;
                    return env -> env.field(name, pos);
                }
                default -> throw new ExpressionException(t.kind == Kind.END ? "expression ends too early"
                        : "unexpected '" + t.text + "'", t.pos);
            }
        }

        private Expression function(Token t, List<Expression> a) {
            String name = t.text;
            int pos = t.pos;
            int n = a.size();
            java.util.function.IntPredicate arity = switch (name) {
                case "today" -> k -> k == 0;
                case "daysSince", "lower", "upper", "trim", "len", "abs", "empty" -> k -> k == 1;
                case "round" -> k -> k == 1 || k == 2;
                case "daysBetween", "min", "max" -> k -> k == 2;
                case "if" -> k -> k == 3;
                default -> throw new ExpressionException("unknown function '" + name + "', available: "
                        + String.join(", ", new java.util.TreeSet<>(FUNCTIONS)), pos);
            };
            if (!arity.test(n)) {
                throw new ExpressionException("wrong number of arguments for " + name + "(): " + n, pos);
            }
            return switch (name) {
                case "today" -> env -> env.today().toString();
                case "daysSince" -> env -> BigDecimal.valueOf(Values.daysBetween(a.get(0).eval(env), env.today(), pos));
                case "daysBetween" -> env -> BigDecimal.valueOf(Values.daysBetween(a.get(0).eval(env), a.get(1).eval(env), pos));
                case "lower" -> env -> Values.lower(a.get(0).eval(env));
                case "upper" -> env -> Values.text(a.get(0).eval(env)).toUpperCase(Locale.ROOT);
                case "trim" -> env -> Values.text(a.get(0).eval(env)).trim();
                case "len" -> env -> {
                    Object v = a.get(0).eval(env);
                    return BigDecimal.valueOf(v instanceof java.util.Collection<?> c ? c.size() : Values.text(v).length());
                };
                case "abs" -> env -> Values.number(a.get(0).eval(env), pos).abs();
                case "empty" -> env -> {
                    Object v = a.get(0).eval(env);
                    return v == null || (v instanceof java.util.Collection<?> c ? c.isEmpty() : Values.text(v).isBlank());
                };
                case "round" -> env -> Values.round(a.get(0).eval(env), n == 2 ? a.get(1).eval(env) : null, pos);
                case "min" -> env -> Values.compare(a.get(0).eval(env), a.get(1).eval(env), pos) <= 0 ? a.get(0).eval(env) : a.get(1).eval(env);
                case "max" -> env -> Values.compare(a.get(0).eval(env), a.get(1).eval(env), pos) >= 0 ? a.get(0).eval(env) : a.get(1).eval(env);
                default -> env -> a.get(0).test(env) ? a.get(1).eval(env) : a.get(2).eval(env); // if(cond, then, else)
            };
        }
    }

    /** Evaluates assignments one after another; later ones see the results of earlier ones. */
    public static void apply(List<Assignment> assignments, Map<String, Object> record, java.time.LocalDate today) {
        for (Assignment a : assignments) {
            record.put(a.field(), a.expression().eval(new Env(record, today)));
        }
    }
}
