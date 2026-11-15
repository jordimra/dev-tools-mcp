package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;
import com.example.mcp.ToolArgs;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta YAML (spec yaml, change add-yaml-tool):
 *   parse    — YAML → JSON canónico (pretty-print, indentación 2, orden de
 *              claves del documento)
 *   format   — YAML → YAML normalizado (estilo block, indentación 2,
 *              orden de claves preservado)
 *   query    — consulta por ruta de claves (a.b.0.c; segmentos enteros
 *              indexan listas; sin coincidencias: array vacío)
 *   validate — parseable + informe de sintaxis con línea/columna (sin
 *              validación por esquema)
 *
 * Parser: snakeyaml 2.3 (design D1) con SafeConstructor (tags estándar;
 * tag desconocido → error). Entrada ≤ 512 KB (design D3), salida acotada a
 * 100 000 caracteres, query a 200 resultados (paridad json/xml).
 */
public class YamlTool implements Tool {

    /** Límite de entrada: 512 KB (524 288 caracteres; design D3). */
    static final int MAX_INPUT = 524_288;
    /** Límite de salida (paridad json/xml). */
    static final int MAX_OUTPUT = 100_000;
    /** Límite de resultados de query (convención 200 entradas). */
    static final int MAX_QUERY_RESULTS = 200;
    /** Longitud máxima del mensaje de error de sintaxis (design D2). */
    static final int MAX_ERROR_CHARS = 500;

    @Override
    public String name() { return "yaml"; }

    @Override
    public String description() {
        return "YAML: parsear a JSON canónico (parse), formateo normalizado a YAML " +
               "(format, indentación 2, orden de claves preservado), consulta por ruta " +
               "de claves (query: a.b.0.c; segmentos enteros indexan listas) y validación " +
               "de sintaxis (validate). Entrada por 'yaml' (texto) o 'file' (ruta); " +
               "'route' solo para query. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string", "enum", List.of("parse", "format", "query", "validate"),
                                 "description", "Operación a realizar"),
                "yaml",   Map.of("type", "string", "description", "Texto YAML (alternativa a 'file')"),
                "file",   Map.of("type", "string", "description", "Ruta a un fichero YAML"),
                "route",  Map.of("type", "string", "description",
                                 "Ruta de claves (query): segmentos separados por punto; los enteros indexan listas (p. ej. a.b.0.c)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = ToolArgs.requiredStr(args, "action");
        return switch (action) {
            case "parse"    -> parse(args);
            case "format"   -> format(args);
            case "query"    -> query(args);
            case "validate" -> validate(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String parse(Map<String, Object> args) {
        Object doc = loadDoc(args);
        return truncateOutput(pretty(doc, 0));
    }

    private String format(Map<String, Object> args) {
        Object doc = loadDoc(args);
        return truncateOutput(dumpYaml(doc));
    }

    private String query(Map<String, Object> args) {
        Object doc = loadDoc(args);
        String route = ToolArgs.requiredStr(args, "route");
        List<Object> matches = evalRoute(doc, route);
        boolean truncated = matches.size() > MAX_QUERY_RESULTS;
        if (truncated) matches = matches.subList(0, MAX_QUERY_RESULTS);
        String out = pretty(matches, 0);
        if (truncated)
            out += "\n\n(query truncada a " + MAX_QUERY_RESULTS + " resultados — límite alcanzado)";
        return truncateOutput(out);
    }

    private String validate(Map<String, Object> args) {
        String text = readInput(args);
        // loadAll recorre los documentos: valida la sintaxis completa e informa
        // de multipágina (comportamiento documentado: se procesa el primero).
        int docs;
        try {
            docs = 0;
            for (Object ignored : newYaml().loadAll(text)) docs++;
        } catch (YAMLException e) {
            throw yamlError(e);
        }
        String out = "Validación exitosa: el documento YAML es parseable.";
        if (docs > 1)
            out += " (multipágina: " + docs + " documentos; se procesa el primero)";
        return out;
    }

    // -------------------------------------------------------------------------
    // Parser (snakeyaml 2.x, design D1/D2)
    // -------------------------------------------------------------------------

    /** Yaml con SafeConstructor (tags estándar) y codePointLimit (design D3). */
    private static Yaml newYaml() {
        LoaderOptions opts = new LoaderOptions();
        opts.setCodePointLimit(MAX_INPUT);
        return new Yaml(new SafeConstructor(opts));
    }

    /**
     * Primer documento del texto de entrada (nulo si está vacío). En un flujo
     * multipágina se procesa el primer documento (comportamiento documentado,
     * design D2): loadAll recorre el flujo y se toma el primero — load() sola
     * lanzaría «expected a single document» ante multipágina.
     */
    private static Object loadDoc(Map<String, Object> args) {
        try {
            var it = newYaml().loadAll(readInput(args)).iterator();
            return it.hasNext() ? it.next() : null;
        } catch (YAMLException e) {
            throw yamlError(e);
        }
    }

    /**
     * Texto de entrada: 'file' (ruta) o 'yaml' (texto), con el límite de 512 KB
     * (design D3: isError indicando el máximo antes de parsear).
     */
    private static String readInput(Map<String, Object> args) {
        String text;
        if (args.get("file") != null) {
            Path p = Path.of(ToolArgs.requiredStr(args, "file"));
            try {
                text = Files.readString(p, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo leer el fichero " + p + ": " + e.getMessage());
            }
        } else if (args.get("yaml") != null) {
            text = ToolArgs.requiredStr(args, "yaml");
        } else {
            throw new IllegalArgumentException(
                "Faltan los parámetros: usa 'yaml' (texto) o 'file' (ruta a fichero YAML)");
        }
        if (text.length() > MAX_INPUT)
            throw new IllegalArgumentException(
                "Entrada demasiado grande: " + text.length() + " caracteres " +
                "(máximo 512 KB = " + MAX_INPUT + " caracteres)");
        return text;
    }

    /** Dumper normalizado: estilo block, indentación 2, unicode, sin ordenar claves. */
    private static String dumpYaml(Object doc) {
        DumperOptions d = new DumperOptions();
        d.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        d.setIndent(2);
        d.setAllowUnicode(true);
        // Orden de claves preservado (design D2): snakeyaml 2.x itera el mapa en
        // su orden natural (SafeConstructor genera LinkedHashMap en orden de
        // documento; la opción sortKeys de 1.x ya no existe en 2.x).
        return new Yaml(d).dump(doc);
    }

    // -------------------------------------------------------------------------
    // query: ruta de claves (design D2)
    // -------------------------------------------------------------------------

    /**
     * Evalúa la ruta sobre el documento: segmentos por punto; un segmento entero
     * indexa listas (negativo o sintaxis no soportada → error); sin coincidencias
     * → lista vacía. Si un nodo resuelto es lista, cada elemento es una
     * coincidencia (paridad de semántica con jsonpath).
     */
    private static List<Object> evalRoute(Object doc, String route) {
        if (route == null || route.isBlank())
            throw new IllegalArgumentException("La ruta no puede estar vacía");
        List<Object> current = new ArrayList<>(List.of(doc));
        for (String seg : route.split("\\.")) {
            current = step(current, seg);
            if (current.isEmpty()) break; // sin coincidencias: array vacío (no es error)
        }
        var out = new ArrayList<Object>();
        for (Object n : current) {
            if (n instanceof List<?> l)
                out.addAll(l); // la ruta resuelve a colección: lista los nodos
            else
                out.add(n);
        }
        return out;
    }

    /** Aplica un segmento (clave de mapa o índice de lista) a cada nodo actual. */
    private static List<Object> step(List<Object> nodes, String seg) {
        var out = new ArrayList<Object>();
        for (Object n : nodes) {
            if (seg.matches("-?\\d+")) {
                int idx = Integer.parseInt(seg);
                if (idx < 0)
                    throw new IllegalArgumentException(
                        "Segmento no soportado: índice negativo '" + seg + "' (solo índices ≥ 0)");
                if (n instanceof List<?> l && idx < l.size()) out.add(l.get(idx));
            } else {
                if (seg.isEmpty())
                    throw new IllegalArgumentException(
                        "Segmento no soportado: nombre de clave vacío en la ruta");
                if (n instanceof Map<?, ?> m && m.containsKey(seg)) out.add(m.get(seg));
            }
        }
        return out;
    }

    // -------------------------------------------------------------------------
    // JSON canónico (mismo estilo que JsonTool.pretty)
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static String truncateOutput(String s) {
        if (s.length() <= MAX_OUTPUT) return s;
        return s.substring(0, MAX_OUTPUT) +
            "\n\n(salida truncada a " + MAX_OUTPUT + " caracteres — límite alcanzado)";
    }

    /**
     * Error de sintaxis como isError (design D2): el mensaje de snakeyaml ya
     * incluye línea/columna («in 'reader', line X, column Y»); se acota a
     * MAX_ERROR_CHARS.
     */
    private static RuntimeException yamlError(Exception e) {
        String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (msg.length() > MAX_ERROR_CHARS) msg = msg.substring(0, MAX_ERROR_CHARS) + "…";
        return new IllegalArgumentException("YAML inválido: " + msg, e);
    }
}
