package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import com.example.mcp.Tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta de plantillas (spec template): subconjunto propio de Mustache,
 * sin dependencias (design D3).
 *
 *   {{var}}      — sustitución con escape HTML por defecto
 *   {{&var}}     — sustitución cruda (sin escape)
 *   {{#sec}}…{{/sec}} — sección: itera listas ({{.}} elemento, {{index}} posición)
 *                        o renderiza una vez si el valor no está vacío
 *   {{^sec}}…{{/sec}} — sección inversa: se renderiza si el valor está vacío,
 *                        es false o no existe
 *
 * Fuera del subconjunto (error explícito): partials (&gt;), lambdas (*),
 * comentarios (%/!) y set (=). Secciones o tags sin cerrar → error.
 */
public class TemplateTool implements Tool {

    private sealed interface Node permits TextNode, VarNode, SectionNode {}
    private record TextNode(String text) implements Node {}
    private record VarNode(String name, boolean raw) implements Node {}
    private record SectionNode(String name, boolean inverted, List<Node> body) implements Node {}

    /** Contexto: valor actual + contexto padre (pila de secciones) + índice de iteración. */
    private record Context(Object value, Context parent, Integer index) {
        Context(Object value) { this(value, null, null); }
        Context(Object value, Context parent) { this(value, parent, null); }
    }

    @Override
    public String name() { return "template"; }

    @Override
    public String description() {
        return "Plantillas estilo Mustache (subconjunto sin dependencias): variables {{var}} con escape " +
               "HTML, crudas {{&var}}, secciones {{#sec}}/{{^sec}} con {{.}} y {{index}}, propiedades " +
               "anidadas a.b. Parámetro 'action' requerido (render).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", Map.of(
                "action",   Map.of("type", "string", "enum", List.of("render"),
                                   "description", "Operación a realizar"),
                "template", Map.of("type", "string", "description", "Plantilla Mustache"),
                "data",     Map.of("type", "string", "description", "Datos JSON (objeto) para sustituir las variables")),
            "required", List.of("action", "template")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        if (!action.equals("render"))
            throw new IllegalArgumentException("Acción desconocida: " + action + " (soportada: render)");

        String template = req(args, "template");
        Object root = parseData(args);
        List<Node> nodes = parseTemplate(template);
        return render(nodes, new Context(root));
    }

    // -------------------------------------------------------------------------
    // Parseo
    // -------------------------------------------------------------------------

    private static List<Node> parseTemplate(String template) {
        var p = new Parser(template);
        List<Node> root = p.parseLevel(null);
        if (p.pos < template.length())
            throw new IllegalArgumentException("Plantilla inválida: contenido sobrante en posición " + p.pos);
        return root;
    }

    private static final class Parser {
        final String t;
        int pos = 0;

        Parser(String t) { this.t = t; }

        /** Parsea un nivel hasta el final de la plantilla o hasta {{/endName}} (consumiéndolo). */
        List<Node> parseLevel(String endName) {
            var out = new ArrayList<Node>();
            var text = new StringBuilder();

            while (true) {
                int open = t.indexOf("{{", pos);
                if (open < 0) {
                    text.append(t, pos, t.length());
                    pos = t.length();
                    if (endName != null)
                        throw new IllegalArgumentException("Sección '" + endName + "' sin cerrar (falta {{/" + endName + "}})");
                    break;
                }
                int close = t.indexOf("}}", open + 2);
                if (close < 0)
                    throw new IllegalArgumentException("Tag sin cerrar: '{{' en posición " + open + " sin '}}'");

                text.append(t, pos, open); // texto antes del tag
                if (text.length() > 0) {
                    out.add(new TextNode(text.toString()));
                    text.setLength(0);
                }

                String inner = t.substring(open + 2, close).trim();
                pos = close + 2;
                if (inner.isEmpty())
                    throw new IllegalArgumentException("Tag vacío en posición " + open);

                char kind = inner.charAt(0);
                boolean marker = kind == '/' || kind == '#' || kind == '^' || kind == '&'
                    || kind == '>' || kind == '*' || kind == '%' || kind == '!' || kind == '=';
                String name = marker ? inner.substring(1).trim() : inner; // variable simple: nombre completo

                switch (kind) {
                    case '/' -> {
                        if (endName == null)
                            throw new IllegalArgumentException("{{/" + name + "}} sin sección abierta");
                        if (!name.equals(endName))
                            throw new IllegalArgumentException("Sección mal cerrada: se esperaba {{/" +
                                endName + "}} pero hay {{/" + name + "}}");
                        return out;
                    }
                    case '#' -> {
                        if (name.isEmpty()) throw new IllegalArgumentException("Sección sin nombre (posición " + open + ")");
                        out.add(new SectionNode(name, false, parseLevel(name)));
                        break;
                    }
                    case '^' -> {
                        if (name.isEmpty()) throw new IllegalArgumentException("Sección sin nombre (posición " + open + ")");
                        out.add(new SectionNode(name, true, parseLevel(name)));
                        break;
                    }
                    case '&' -> {
                        if (name.isEmpty()) throw new IllegalArgumentException("Variable sin nombre (posición " + open + ")");
                        out.add(new VarNode(name, true));
                        break;
                    }
                    case '>' -> throw unsupported("partial", name, open);
                    case '*' -> throw unsupported("lambda", name, open);
                    case '%', '!' ->
                        throw new IllegalArgumentException("Comentarios no soportados en este subconjunto (posición " + open + ")");
                    case '=' ->
                        throw new IllegalArgumentException("Set no soportado en este subconjunto (posición " + open + ")");
                    default -> {
                        if (name.isEmpty()) throw new IllegalArgumentException("Variable sin nombre (posición " + open + ")");
                        out.add(new VarNode(name, false));
                    }
                }
            }
            if (text.length() > 0) out.add(new TextNode(text.toString()));
            return out;
        }

        private static IllegalArgumentException unsupported(String cosa, String name, int pos) {
            return new IllegalArgumentException(cosa + " no soportada en este subconjunto: " + name + " (posición " + pos + ")");
        }
    }

    // -------------------------------------------------------------------------
    // Renderizado
    // -------------------------------------------------------------------------

    private String render(List<Node> nodes, Context ctx) {
        var sb = new StringBuilder();
        renderInto(nodes, ctx, sb);
        return sb.toString();
    }

    private void renderInto(List<Node> nodes, Context ctx, StringBuilder sb) {
        for (Node n : nodes) {
            switch (n) {
                case TextNode t -> sb.append(t.text());
                case VarNode v -> {
                    Object val = lookup(v.name(), ctx);
                    if (val == null) break; // variable ausente → cadena vacía (no es error)
                    String s = String.valueOf(val);
                    sb.append(v.raw() ? s : htmlEscape(s));
                }
                case SectionNode s -> {
                    Object val = lookup(s.name(), ctx);
                    if (s.inverted()) {
                        if (isEmpty(val)) renderInto(s.body(), ctx, sb);
                    } else if (val instanceof List<?> list) {
                        int i = 0;
                        for (Object item : list) {
                            renderInto(s.body(), new Context(item, ctx, i), sb);
                            i++;
                        }
                    } else if (!isEmpty(val)) {
                        renderInto(s.body(), new Context(val, ctx), sb);
                    }
                }
            }
        }
    }

    private static Object lookup(String name, Context ctx) {
        if (name.equals(".")) return ctx == null ? null : ctx.value();
        if (name.equals("index")) {
            Context c = ctx;
            while (c != null) {
                if (c.index() != null) return c.index();
                c = c.parent();
            }
            return null;
        }
        Context c = ctx;
        while (c != null) {
            Object v = lookupIn(name, c.value());
            if (v != null) return v;
            c = c.parent();
        }
        return null;
    }

    /** Resuelve una (posiblemente anidada) propiedad en un valor; null si no existe. */
    private static Object lookupIn(String name, Object v) {
        if (v == null) return null;
        if (!(v instanceof Map<?, ?> m)) {
            return name.equals(".") ? v : null;
        }
        if (name.equals(".")) return m.get(".");
        String[] parts = name.split("\\.");
        Object cur = m;
        for (String part : parts) {
            if (cur instanceof Map<?, ?> cm) {
                cur = cm.get(part);
            } else if (cur instanceof List<?> cl) {
                try {
                    cur = cl.get(Integer.parseInt(part));
                } catch (NumberFormatException | IndexOutOfBoundsException e) {
                    return null;
                }
            } else {
                return null;
            }
            if (cur == null) return null;
        }
        return cur;
    }

    /** Vacío para secciones: null, false, cadena vacía o colección/mapa vacío (0 es no vacío). */
    private static boolean isEmpty(Object v) {
        if (v == null) return true;
        if (v instanceof Boolean b) return b == Boolean.FALSE;
        if (v instanceof String s) return s.isEmpty();
        if (v instanceof List<?> l) return l.isEmpty();
        if (v instanceof Map<?, ?> m) return m.isEmpty();
        return false;
    }

    private static String htmlEscape(String s) {
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static Object parseData(Map<String, Object> args) {
        Object d = args.get("data");
        if (d == null) return Map.of();
        if (d instanceof Map<?, ?> m) return m; // ya es objeto (cliente que no lo serializa)
        try {
            return JsonUtil.parse(d.toString());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("El argumento 'data' no es JSON válido: " + e.getMessage());
        }
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
