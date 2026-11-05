package com.example.mcp;

import java.util.*;

/**
 * Parser/serializer JSON mínimo sin dependencias externas.
 * Soporta objetos, arrays, strings, números, booleanos y null.
 */
public class JsonUtil {

    // -------------------------------------------------------------------------
    // Serialización
    // -------------------------------------------------------------------------

    public static String toJson(Object value) {
        if (value == null) return "null";
        if (value instanceof String s) return escapeString(s);
        if (value instanceof Boolean || value instanceof Number) return value.toString();
        if (value instanceof Map<?, ?> map) {
            var sb = new StringBuilder("{");
            boolean first = true;
            for (var entry : map.entrySet()) {
                if (!first) sb.append(",");
                sb.append(escapeString(entry.getKey().toString()));
                sb.append(":");
                sb.append(toJson(entry.getValue()));
                first = false;
            }
            return sb.append("}").toString();
        }
        if (value instanceof List<?> list) {
            var sb = new StringBuilder("[");
            boolean first = true;
            for (var item : list) {
                if (!first) sb.append(",");
                sb.append(toJson(item));
                first = false;
            }
            return sb.append("]").toString();
        }
        // Fallback: tratar como string
        return escapeString(value.toString());
    }

    private static String escapeString(String s) {
        var sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"'  -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default   -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append("\"").toString();
    }

    // -------------------------------------------------------------------------
    // Parsing
    // -------------------------------------------------------------------------

    /** Parsea un JSON y devuelve Map, List, String, Number, Boolean o null. */
    public static Object parse(String json) {
        return new Parser(json.strip()).parseValue();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        return (Map<String, Object>) parse(json);
    }

    private static class Parser {
        private final String src;
        private int pos;

        Parser(String src) { this.src = src; }

        Object parseValue() {
            skipWs();
            if (pos >= src.length()) throw new RuntimeException("JSON vacío");
            char c = src.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true",  Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null",  null);
                default  -> parseNumber();
            };
        }

        Map<String, Object> parseObject() {
            expect('{');
            var map = new LinkedHashMap<String, Object>();
            skipWs();
            if (peek() == '}') { pos++; return map; }
            do {
                skipWs();
                String key = parseString();
                skipWs(); expect(':');
                Object val = parseValue();
                map.put(key, val);
                skipWs();
            } while (pos < src.length() && src.charAt(pos) == ',' && pos++ >= 0);
            expect('}');
            return map;
        }

        List<Object> parseArray() {
            expect('[');
            var list = new ArrayList<Object>();
            skipWs();
            if (peek() == ']') { pos++; return list; }
            do {
                list.add(parseValue());
                skipWs();
            } while (pos < src.length() && src.charAt(pos) == ',' && pos++ >= 0);
            expect(']');
            return list;
        }

        String parseString() {
            expect('"');
            var sb = new StringBuilder();
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    char esc = src.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            String hex = src.substring(pos, pos + 4); pos += 4;
                            sb.append((char) Integer.parseInt(hex, 16));
                        }
                        default -> sb.append(esc);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new RuntimeException("String no cerrado");
        }

        Number parseNumber() {
            int start = pos;
            if (pos < src.length() && src.charAt(pos) == '-') pos++;
            while (pos < src.length() && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.' || src.charAt(pos) == 'e' || src.charAt(pos) == 'E' || src.charAt(pos) == '+' || src.charAt(pos) == '-'))
                pos++;
            String num = src.substring(start, pos);
            if (num.contains(".") || num.contains("e") || num.contains("E"))
                return Double.parseDouble(num);
            return Long.parseLong(num);
        }

        Object parseLiteral(String literal, Object value) {
            if (src.startsWith(literal, pos)) { pos += literal.length(); return value; }
            throw new RuntimeException("Literal inesperado en pos " + pos);
        }

        void skipWs() {
            while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) pos++;
        }

        char peek() { return pos < src.length() ? src.charAt(pos) : 0; }

        void expect(char c) {
            skipWs();
            if (pos >= src.length() || src.charAt(pos) != c)
                throw new RuntimeException("Esperaba '" + c + "' en pos " + pos + ", encontré: " + (pos < src.length() ? src.charAt(pos) : "EOF"));
            pos++;
        }
    }
}
