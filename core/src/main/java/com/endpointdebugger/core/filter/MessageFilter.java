package com.endpointdebugger.core.filter;

import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import java.util.ArrayList;
import java.util.List;

/**
 * A parsed filter expression: {@code cond (AND cond)*} where
 * {@code cond := path op value}, {@code op} is one of {@code = != contains > <}.
 */
public final class MessageFilter {

    public static final MessageFilter MATCH_ALL = new MessageFilter(List.of());

    private enum Op { EQ, NE, CONTAINS, GT, LT }

    private record Condition(String path, Op op, String value) {

        boolean test(DecodedNode root) {
            for (DecodedNode node : root.findAll(path)) {
                if (node.value() != null && holds(node.value())) {
                    return true;
                }
            }
            return false;
        }

        private boolean holds(String actual) {
            switch (op) {
                case CONTAINS:
                    return actual.contains(value);
                case EQ:
                    return equal(actual);
                case NE:
                    return !equal(actual);
                case GT:
                case LT:
                    Double a = parseNumber(actual);
                    Double b = parseNumber(value);
                    if (a == null || b == null) {
                        return false;
                    }
                    return op == Op.GT ? a > b : a < b;
                default:
                    return false;
            }
        }

        private boolean equal(String actual) {
            Double a = parseNumber(actual);
            Double b = parseNumber(value);
            return a != null && b != null ? a.doubleValue() == b.doubleValue() : actual.equals(value);
        }
    }

    /** A lexical token; {@code word} tokens are bare or quoted text, {@code op} tokens are symbolic operators. */
    private record Token(String text, boolean quoted, boolean symbol) {}

    private final List<Condition> conditions;

    private MessageFilter(List<Condition> conditions) {
        this.conditions = conditions;
    }

    public static MessageFilter parse(String expr) throws FilterSyntaxException {
        if (expr == null || expr.isBlank()) {
            return MATCH_ALL;
        }
        List<Token> tokens = tokenize(expr);
        List<Condition> conditions = new ArrayList<>();
        int i = 0;
        while (true) {
            if (i >= tokens.size() || tokens.get(i).symbol() || tokens.get(i).quoted()) {
                throw new FilterSyntaxException("Expected a field path at position " + (i + 1));
            }
            String path = tokens.get(i++).text();
            if (i >= tokens.size()) {
                throw new FilterSyntaxException("Expected an operator after '" + path + "'");
            }
            Token opToken = tokens.get(i++);
            Op op = toOp(opToken);
            if (i >= tokens.size()) {
                throw new FilterSyntaxException("Expected a value after '" + opToken.text() + "'");
            }
            Token valueToken = tokens.get(i++);
            if (valueToken.symbol()) {
                throw new FilterSyntaxException("Expected a value after '" + opToken.text()
                    + "' but found '" + valueToken.text() + "'");
            }
            conditions.add(new Condition(path, op, valueToken.text()));
            if (i >= tokens.size()) {
                return new MessageFilter(List.copyOf(conditions));
            }
            Token and = tokens.get(i++);
            if (and.symbol() || and.quoted() || !and.text().equalsIgnoreCase("AND")) {
                throw new FilterSyntaxException("Expected AND but found '" + and.text() + "'");
            }
        }
    }

    public boolean test(CapturedMessage m) {
        if (conditions.isEmpty()) {
            return true;
        }
        if (!(m.result() instanceof DecodeResult.Ok ok)) {
            return false;
        }
        for (Condition c : conditions) {
            if (!c.test(ok.root())) {
                return false;
            }
        }
        return true;
    }

    private static Op toOp(Token t) throws FilterSyntaxException {
        if (!t.quoted()) {
            switch (t.text().toLowerCase()) {
                case "=": return Op.EQ;
                case "!=": return Op.NE;
                case ">": return Op.GT;
                case "<": return Op.LT;
                case "contains": return Op.CONTAINS;
                default: break;
            }
        }
        throw new FilterSyntaxException("Unknown operator '" + t.text() + "' (use =, !=, contains, >, <)");
    }

    private static boolean isSymbolChar(char c) {
        return c == '=' || c == '!' || c == '>' || c == '<';
    }

    private static List<Token> tokenize(String s) throws FilterSyntaxException {
        List<Token> tokens = new ArrayList<>();
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '"') {
                int end = s.indexOf('"', i + 1);
                if (end < 0) {
                    throw new FilterSyntaxException("Unterminated quoted value");
                }
                tokens.add(new Token(s.substring(i + 1, end), true, false));
                i = end + 1;
            } else if (isSymbolChar(c)) {
                int start = i;
                while (i < n && isSymbolChar(s.charAt(i))) {
                    i++;
                }
                tokens.add(new Token(s.substring(start, i), false, true));
            } else {
                int start = i;
                while (i < n && !Character.isWhitespace(s.charAt(i)) && !isSymbolChar(s.charAt(i))
                        && s.charAt(i) != '"') {
                    i++;
                }
                tokens.add(new Token(s.substring(start, i), false, false));
            }
        }
        return tokens;
    }

    private static Double parseNumber(String s) {
        try {
            return Double.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
