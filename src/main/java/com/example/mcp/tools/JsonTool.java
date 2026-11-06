package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Herramienta JSON (spec json):
 *   parse    — validar y pretty-print
 *   format   — pretty-print (alias de parse)
 *   jsonpath — subconjunto documentado: $, .prop, [índice], ..prop, [?campo==valor]
 *   validate — subconjunto de JSON Schema: type, required, properties, items,
 *              enum, minimum, maximum, minLength, maxLength, pattern
 *
 * Sin dependencias nuevas: parseo con JsonUtil del proyecto.
 */
public class JsonTool implements Tool {

    private static final int MAX_OUTPUT = 100_000;

    private static final Set<String> SCHEMA_KEYWORDS = Set.of(
        "type", "required", "properties", "items", "enum",
        "minimum", "maximum", "minLength", "maxLength", "pattern");

    @Override
    public String name() { return "json"; }

    @Override
    public String description() {
        return "JSON: validar y formatear (parse, format), consultar con JSONPath (jsonpath) y " +
               "validar contra un JSON Schema local (validate). Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",  Map.of("type", "string", "enum", List.of("parse", "format", "jsonpath", "validate"),
                                  "description", "Operación a realizar"),
                "json",    Map.of("type", "string", "description", "Texto JSON (alternativa a 'path')"),
                "path",    Map.of("type", "string", "description", "Ruta a un fichero JSON"),
                "expr",    Map.of("type", "string", "description", "Expresión JSONPath (jsonpath): $, .prop, [índice], ..prop, [?campo==valor]"),
                "schema",  Map.of("type", "string", "description", "Ruta al fichero JSON Schema (validate)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "parse"    -> formatJson(args);
            case "format"   -> formatJson(args);
            case "jsonpath" -> jsonPath(args);
            case "validate" -> validate(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String formatJson(Map<String, Object> args) {
        Object doc = parseDoc(args);
        return truncate(pretty(doc, 0));
    }

    private String jsonPath(Map<String, Object> args) {
        Object doc   = parseDoc(args);
        String expr  = req(args, "expr");
        List<Object> matches = evalPath(doc, expr);
        return truncate(pretty(matches, 0));
    }

    private String validate(Map<String, Object> args) {
        Object doc = parseDoc(args);

        Map<String, Object> schema;
        try {
            Object parsed = JsonUtil.parseObject(Files.readString(Path.of(req(args, "schema")), StandardCharsets.UTF_8));
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) parsed;
            schema = m;
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el esquema: " + e.getMessage());
        } catch (Exception e) {
            throw new IllegalArgumentException("El esquema no es un objeto JSON válido: " + e.getMessage());
        }
        checkKeywords(schema);

        var errors = new ArrayList<String>();
        validateNode(doc, schema, "", errors);
        if (!errors.isEmpty())
            throw new IllegalArgumentException("El documento no cumple el esquema:\n" + String.join("\n", errors));
        return "Validación exitosa: el documento cumple el esquema.";
    }

    // -------------------------------------------------------------------------
    // JSONPath (subconjunto documentado)
    // -------------------------------------------------------------------------

    private static List<Object> evalPath(Object root, String path) {
        if (!path.startsWith("$"))
            throw new IllegalArgumentException("El JSONPath debe empezar por '$'");
        String rest = path.substring(1);
        List<Object> current = List.of(root);

        int i = 0;
        while (i < rest.length()) {
            char c = rest.charAt(i);
            if (c == '.') {
                if (i + 1 < rest.length() && rest.charAt(i + 1) == '.') {
                    int start = i + 2;
                    int end = nextSegment(rest, start);
                    String name = validName(rest.substring(start, end));
                    current = recursiveSearch(current, name);
                    i = end;
                } else {
                    int start = i + 1;
                    int end = nextSegment(rest, start);
                    String name = validName(rest.substring(start, end));
                    current = mapProperty(current, name);
                    i = end;
                }
            } else if (c == '[') {
                int close = rest.indexOf(']', i);
                if (close < 0) throw new IllegalArgumentException("Corchete sin cerrar en el JSONPath");
                String inner = rest.substring(i + 1, close).trim();
                if (inner.startsWith("?")) {
                    current = filterArray(current, inner.substring(1).trim());
                } else if (inner.matches("-?\\d+")) {
                    current = indexArray(current, Integer.parseInt(inner));
                } else {
                    throw new IllegalArgumentException("JSONPath no soportado: '[' + '" + inner + "' + ']'. " +
                        "Subconjunto soportado: $.prop, [índice], ..prop, [?campo==valor]");
                }
                i = close + 1;
            } else {
                throw new IllegalArgumentException("JSONPath no soportado en posición " + (i + 2) + ": '" +
                    rest.substring(i) + "'. Subconjunto soportado: $.prop, [índice], ..prop, [?campo==valor]");
            }
        }
        return current;
    }

    /** Fin del segmento actual (nombre hasta '.', '[' o fin). */
    private static int nextSegment(String s, int start) {
        int end = start;
        while (end < s.length() && s.charAt(end) != '.' && s.charAt(end) != '[') end++;
        return end;
    }

    /** Nombre de propiedad válido del subconjunto; lo demás es sintaxis no soportada. */
    private static String validName(String name) {
        if (!name.matches("[A-Za-z0-9_$-]+"))
            throw new IllegalArgumentException("JSONPath no soportado: '" + name +
                "'. Nombres de propiedad: [A-Za-z0-9_$-]+");
        return name;
    }

    private static List<Object> mapProperty(List<Object> nodes, String name) {
        var out = new ArrayList<Object>();
        for (Object n : nodes) {
            if (n instanceof Map<?, ?> m && m.containsKey(name)) out.add(m.get(name));
        }
        return out;
    }

    private static List<Object> recursiveSearch(List<Object> nodes, String name) {
        var out = new ArrayList<Object>();
        for (Object n : nodes) collectRecursive(n, name, out);
        return out;
    }

    private static void collectRecursive(Object node, String name, List<Object> out) {
        if (node instanceof Map<?, ?> m) {
            if (m.containsKey(name)) out.add(m.get(name));
            for (Object v : m.values()) collectRecursive(v, name, out);
        } else if (node instanceof List<?> l) {
            for (Object v : l) collectRecursive(v, name, out);
        }
    }

    private static List<Object> indexArray(List<Object> nodes, int idx) {
        var out = new ArrayList<Object>();
        for (Object n : nodes) {
            if (n instanceof List<?> l && idx >= 0 && idx < l.size()) out.add(l.get(idx));
        }
        return out;
    }

    private static List<Object> filterArray(List<Object> nodes, String cond) {
        int eq = cond.indexOf("==");
        if (eq < 0)
            throw new IllegalArgumentException("Filtro JSONPath no soportado: '" + cond +
                "'. Uso: [?campo==valor]");
        String field = cond.substring(0, eq).trim();
        Object value = parseFilterValue(cond.substring(eq + 2).trim());

        var out = new ArrayList<Object>();
        for (Object n : nodes) {
            if (n instanceof List<?> l) {
                for (Object e : l)
                    if (e instanceof Map<?, ?> m && valuesEqual(m.get(field), value)) out.add(e);
            } else if (n instanceof Map<?, ?> m && valuesEqual(m.get(field), value)) {
                out.add(n);
            }
        }
        return out;
    }

    private static Object parseFilterValue(String raw) {
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2)
            return raw.substring(1, raw.length() - 1);
        if (raw.equals("true")) return Boolean.TRUE;
        if (raw.equals("false")) return Boolean.FALSE;
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ignored) { }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ignored) { }
        return raw;
    }

    private static boolean valuesEqual(Object a, Object b) {
        if (a == null || b == null) return a == b;
        if (a instanceof Number na && b instanceof Number nb)
            return Double.compare(na.doubleValue(), nb.doubleValue()) == 0;
        if (a instanceof Boolean || b instanceof Boolean) return a.equals(b);
        return a.toString().equals(b.toString());
    }

    // -------------------------------------------------------------------------
    // JSON Schema (subconjunto documentado)
    // -------------------------------------------------------------------------

    private static void checkKeywords(Map<String, Object> schema) {
        for (String k : schema.keySet())
            if (!SCHEMA_KEYWORDS.contains(k))
                throw new IllegalArgumentException("Keyword no soportada en el esquema JSON: '" + k +
                    "'. Soportadas: " + String.join(", ", List.of(
                        "type", "required", "properties", "items", "enum",
                        "minimum", "maximum", "minLength", "maxLength", "pattern")));
        if (schema.get("properties") instanceof Map<?, ?> props)
            for (Object v : props.values())
                if (v instanceof Map<?, ?> m) checkKeywords(stringMap(m));
        if (schema.get("items") instanceof Map<?, ?> items)
            checkKeywords(stringMap(items));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> stringMap(Map<?, ?> m) { return (Map<String, Object>) m; }

    private static void validateNode(Object value, Map<String, Object> schema, String pointer, List<String> errors) {
        if (schema.get("type") instanceof String t) {
            if (!typeMatches(value, t)) {
                errors.add((pointer.isEmpty() ? "/" : pointer) + ": esperado tipo '" + t +
                    "', obtenido '" + jsonType(value) + "'");
                return; // con el tipo fallando, el resto de keywords no aplica
            }
        }

        if (value instanceof Map<?, ?> m) {
            if (schema.get("required") instanceof List<?> req)
                for (Object r : req)
                    if (!m.containsKey(r.toString()))
                        errors.add((pointer.isEmpty() ? "/" : pointer) +
                            ": falta la propiedad requerida '" + r + "'");
            if (schema.get("properties") instanceof Map<?, ?> props)
                for (Map.Entry<?, ?> e : props.entrySet())
                    if (m.containsKey(e.getKey()))
                        validateNode(m.get(e.getKey()), stringMap((Map<?, ?>) e.getValue()),
                            pointer + "/" + e.getKey(), errors);
        }

        if (value instanceof List<?> l) {
            if (schema.get("items") instanceof Map<?, ?> items)
                for (int i = 0; i < l.size(); i++)
                    validateNode(l.get(i), stringMap(items), pointer + "/" + i, errors);
        }

        if (schema.get("enum") instanceof List<?> en) {
            boolean ok = en.stream().anyMatch(v -> valuesEqual(v, value));
            if (!ok) errors.add((pointer.isEmpty() ? "/" : pointer) + ": el valor no está en el enum");
        }

        if (value instanceof Number n) {
            if (schema.get("minimum") instanceof Number min && n.doubleValue() < min.doubleValue())
                errors.add((pointer.isEmpty() ? "/" : pointer) + ": " + n + " es menor que minimum " + min);
            if (schema.get("maximum") instanceof Number max && n.doubleValue() > max.doubleValue())
                errors.add((pointer.isEmpty() ? "/" : pointer) + ": " + n + " es mayor que maximum " + max);
        }

        if (value instanceof String s) {
            if (schema.get("minLength") instanceof Number min && s.length() < ((Number) min).intValue())
                errors.add((pointer.isEmpty() ? "/" : pointer) + ": longitud " + s.length() +
                    " menor que minLength " + min);
            if (schema.get("maxLength") instanceof Number max && s.length() > ((Number) max).intValue())
                errors.add((pointer.isEmpty() ? "/" : pointer) + ": longitud " + s.length() +
                    " mayor que maxLength " + max);
            if (schema.get("pattern") instanceof String pat &&
                !Pattern.compile(pat).matcher(s).find())
                errors.add((pointer.isEmpty() ? "/" : pointer) + ": no coincide con el patrón '" + pat + "'");
        }
    }

    private static String jsonType(Object v) {
        if (v == null) return "null";
        if (v instanceof Boolean) return "boolean";
        if (v instanceof Integer || v instanceof Long) return "integer";
        if (v instanceof Number) return "number";
        if (v instanceof String) return "string";
        if (v instanceof List) return "array";
        if (v instanceof Map) return "object";
        return v.getClass().getSimpleName();
    }

    private static boolean typeMatches(Object v, String type) {
        return switch (type) {
            case "null" -> v == null;
            case "boolean" -> v instanceof Boolean;
            case "integer" -> v instanceof Integer || v instanceof Long;
            case "number" -> v instanceof Number;
            case "string" -> v instanceof String;
            case "array" -> v instanceof List;
            case "object" -> v instanceof Map;
            default -> false;
        };
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Object parseDoc(Map<String, Object> args) {
        String text;
        if (args.get("path") != null) {
            Path p = Path.of(req(args, "path"));
            try {
                text = Files.readString(p, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo leer el fichero " + p + ": " + e.getMessage());
            }
        } else {
            text = req(args, "json");
        }
        try {
            return JsonUtil.parse(text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("JSON inválido: " + e.getMessage());
        }
    }

    private static String pretty(Object v, int depth) {
        if (v == null) return "null";
        if (v instanceof String || v instanceof Boolean || v instanceof Number)
            return JsonUtil.toJson(v);
        String pad = "  ".repeat(depth + 1);
        String padOut = "  ".repeat(depth);
        if (v instanceof Map<?, ?> m) {
            if (m.isEmpty()) return "{}";
            var sb = new StringBuilder("{\n");
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) sb.append(",\n");
                sb.append(pad).append(JsonUtil.toJson(String.valueOf(e.getKey()))).append(": ")
                  .append(pretty(e.getValue(), depth + 1));
                first = false;
            }
            return sb.append("\n").append(padOut).append("}").toString();
        }
        if (v instanceof List<?> l) {
            if (l.isEmpty()) return "[]";
            var sb = new StringBuilder("[\n");
            boolean first = true;
            for (Object e : l) {
                if (!first) sb.append(",\n");
                sb.append(pad).append(pretty(e, depth + 1));
                first = false;
            }
            return sb.append("\n").append(padOut).append("]").toString();
        }
        return JsonUtil.toJson(v);
    }

    private static String truncate(String s) {
        if (s.length() <= MAX_OUTPUT) return s;
        return s.substring(0, MAX_OUTPUT) +
            "\n\n(salida truncada a " + MAX_OUTPUT + " caracteres — límite alcanzado)";
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
