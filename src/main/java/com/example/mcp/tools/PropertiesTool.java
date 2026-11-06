package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Herramienta de configuración (spec properties):
 *   read   — lista las parejas clave/valor (con sección en .ini), acotado a
 *            500 claves con aviso de truncamiento
 *   set    — inserta o reemplaza una clave (sección opcional en .ini),
 *            preservando el resto del fichero
 *   delete — elimina una clave (idempotente: si no existe, no es error)
 *
 * Formatos: .properties, .ini, .env (detectado por extensión o por 'format').
 * Operación por líneas: se conservan comentarios y orden siempre que sea posible.
 */
public class PropertiesTool implements Tool {

    private static final int MAX_KEYS = 500;
    private static final Pattern SECTION = Pattern.compile("\\s*\\[([^\\]]+)\\]");

    private record Entry(int line, String section, String key, String value) {}

    @Override
    public String name() { return "properties"; }

    @Override
    public String description() {
        return "Ficheros de configuración (.properties, .ini, .env): leer (read), " +
               "insertar/reemplazar una clave (set) y borrar una clave (delete, idempotente). " +
               "El formato se detecta por extensión o con el argumento 'format'. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",  Map.of("type", "string", "enum", List.of("read", "set", "delete"),
                                 "description", "Operación a realizar"),
                "path",    Map.of("type", "string", "description", "Ruta del fichero de configuración"),
                "format",  Map.of("type", "string", "enum", List.of("properties", "ini", "env"),
                                 "description", "Formato explícito (si la extensión no lo determina)"),
                "key",     Map.of("type", "string", "description", "Clave (set, delete)"),
                "value",   Map.of("type", "string", "description", "Valor (set)"),
                "section", Map.of("type", "string", "description", "Sección (formato ini; opcional en set/delete)"))),
            "required", List.of("action", "path")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "read"   -> read(args);
            case "set"    -> set(args);
            case "delete" -> delete(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String read(Map<String, Object> args) {
        Path p = requireExists(args);
        String format = formatOf(args, p);
        List<Entry> entries = parseEntries(readLines(p), format);

        int shown = Math.min(entries.size(), MAX_KEYS);
        var out = new StringBuilder();

        if (format.equals("ini")) {
            var bySection = new LinkedHashMap<String, List<Entry>>();
            for (var e : entries)
                bySection.computeIfAbsent(e.section() == null ? "global" : e.section(), k -> new ArrayList<>()).add(e);
            for (var se : bySection.entrySet()) {
                out.append('[').append(se.getKey()).append("]\n");
                out.append(table(List.of("clave", "valor", "línea"),
                    se.getValue().stream().limit(shown).map(e -> new String[]{e.key(), e.value(), String.valueOf(e.line())}).toList()));
                out.append('\n');
            }
        } else {
            out.append(table(List.of("clave", "valor", "línea"),
                entries.stream().limit(shown).map(e -> new String[]{e.key(), e.value(), String.valueOf(e.line())}).toList()));
        }

        out.append(entries.size()).append(" clave(s)");
        if (entries.size() > shown)
            out.append(" (límite de ").append(MAX_KEYS).append(" claves alcanzado)");
        return out.toString();
    }

    private String set(Map<String, Object> args) {
        Path p = requireExists(args);
        String key     = req(args, "key");
        String value   = String.valueOf(args.getOrDefault("value", ""));
        String format  = formatOf(args, p);
        String section = opt(args, "section");
        checkSection(format, section);

        List<String> lines = new ArrayList<>(readLines(p));

        if (format.equals("ini")) {
            return setIni(lines, key, value, section, p);
        }

        for (int i = 0; i < lines.size(); i++) {
            String[] kv = kvOf(lines.get(i), format);
            if (kv != null && kv[0].equals(key)) {
                lines.set(i, key + "=" + value);
                writeLines(p, lines);
                return "Clave '" + key + "' actualizada (línea " + (i + 1) + ")";
            }
        }
        lines.add(key + "=" + value);
        writeLines(p, lines);
        return "Clave '" + key + "' añadida al final del fichero";
    }

    private String delete(Map<String, Object> args) {
        Path p = requireExists(args);
        String key     = req(args, "key");
        String format  = formatOf(args, p);
        String section = opt(args, "section");
        checkSection(format, section);

        List<String> lines = readLines(p);

        int from = 0, to = lines.size();
        if (format.equals("ini") && section != null) {
            int[] range = sectionRange(lines, section);
            if (range == null)
                return "No había nada que borrar: la sección [" + section + "] no existía (idempotente)";
            from = range[0] + 1;
            to   = range[1];
        }

        List<String> kept = new ArrayList<>();
        int removed = 0;
        for (int i = 0; i < lines.size(); i++) {
            boolean inScope = i >= from && i < to;
            String[] kv = inScope ? kvOf(lines.get(i), format) : null;
            if (inScope && kv != null && kv[0].equals(key)) {
                removed++;
            } else {
                kept.add(lines.get(i));
            }
        }

        if (removed == 0)
            return "No había nada que borrar: la clave '" + key + "' no existía (idempotente)";
        writeLines(p, kept);
        return "Clave '" + key + "' eliminada (" + removed + " línea(s))";
    }

    // -------------------------------------------------------------------------
    // INI
    // -------------------------------------------------------------------------

    private String setIni(List<String> lines, String key, String value, String section, Path p) {
        int from = 0;
        int to;
        if (section == null) {
            to = firstSectionIndex(lines); // sección global: antes de la primera cabecera
        } else {
            int[] range = sectionRange(lines, section);
            if (range == null) {
                if (!lines.isEmpty() && !lines.get(lines.size() - 1).isBlank()) lines.add("");
                lines.add("[" + section + "]");
                lines.add(key + "=" + value);
                writeLines(p, lines);
                return "Sección [" + section + "] y clave '" + key + "' creadas al final del fichero";
            }
            from = range[0] + 1;
            to   = range[1];
        }

        for (int i = from; i < to; i++) {
            String[] kv = kvOf(lines.get(i), "ini");
            if (kv != null && kv[0].equals(key)) {
                lines.set(i, key + "=" + value);
                writeLines(p, lines);
                return "Clave '" + key + "' actualizada" +
                    (section != null ? " en [" + section + "]" : " (global)") + " (línea " + (i + 1) + ")";
            }
        }
        int insertAt = to;
        while (insertAt > from && lines.get(insertAt - 1).isBlank()) insertAt--;
        lines.add(insertAt, key + "=" + value);
        writeLines(p, lines);
        return "Clave '" + key + "' añadida" + (section != null ? " a la sección [" + section + "]" : " a la sección global");
    }

    /** Índice de la primera cabecera de sección, o el tamaño si no hay ninguna. */
    private static int firstSectionIndex(List<String> lines) {
        for (int i = 0; i < lines.size(); i++)
            if (SECTION.matcher(lines.get(i).strip()).matches()) return i;
        return lines.size();
    }

    /** [índiceCabecera, índiceFin) de la sección, o null si no existe. */
    private static int[] sectionRange(List<String> lines, String section) {
        int header = -1;
        for (int i = 0; i < lines.size(); i++) {
            var m = SECTION.matcher(lines.get(i).strip());
            if (m.matches() && m.group(1).equals(section)) { header = i; break; }
        }
        if (header < 0) return null;
        int end = header + 1;
        while (end < lines.size() && !SECTION.matcher(lines.get(end).strip()).matches()) end++;
        return new int[]{header, end};
    }

    // -------------------------------------------------------------------------
    // Análisis
    // -------------------------------------------------------------------------

    private List<Entry> parseEntries(List<String> lines, String format) {
        var out = new ArrayList<Entry>();
        String section = null;
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).strip();
            if (t.isEmpty() || isComment(format, t)) continue;
            if (format.equals("ini")) {
                var m = SECTION.matcher(t);
                if (m.matches()) { section = m.group(1); continue; }
            }
            if (format.equals("env") && t.startsWith("export ") && t.length() > 7)
                t = t.substring(7).strip();
            String[] kv = splitKeyValue(t, format);
            if (kv != null) out.add(new Entry(i + 1, section, kv[0], kv[1]));
        }
        return out;
    }

    /** Clave/valor de una línea, o null si no es una pareja. */
    private static String[] kvOf(String line, String format) {
        String t = line.strip();
        if (t.isEmpty() || isComment(format, t)) return null;
        if (SECTION.matcher(t).matches()) return null;
        if (format.equals("env") && t.startsWith("export ") && t.length() > 7)
            t = t.substring(7).strip();
        return splitKeyValue(t, format);
    }

    /**
     * Divide una pareja clave/valor. Separadores: '=' (todos), ':' (ini/properties),
     * espacio (solo properties). Escapes con barra invertida se respetan.
     */
    private static String[] splitKeyValue(String t, String format) {
        int idx = firstUnescaped(t, '=');
        if (idx < 0 && !format.equals("env")) idx = firstUnescaped(t, ':');
        if (idx >= 0) {
            return new String[]{t.substring(0, idx).strip(), t.substring(idx + 1).strip()};
        }
        if (format.equals("properties")) {
            int ws = t.indexOf(' ');
            if (ws >= 1) return new String[]{t.substring(0, ws), t.substring(ws + 1).strip()};
        }
        return null;
    }

    private static int firstUnescaped(String s, char c) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\\') { i++; continue; }
            if (s.charAt(i) == c) return i;
        }
        return -1;
    }

    private static boolean isComment(String format, String t) {
        char c = t.charAt(0);
        return switch (format) {
            case "properties" -> c == '#' || c == '!';
            case "ini"        -> c == '#' || c == ';';
            default           -> c == '#';
        };
    }

    private static String formatOf(Map<String, Object> args, Path p) {
        Object f = args.get("format");
        if (f != null) {
            String fmt = f.toString().toLowerCase(Locale.ROOT);
            if (fmt.equals("properties") || fmt.equals("ini") || fmt.equals("env")) return fmt;
            throw new IllegalArgumentException("Formato no soportado: '" + f + "'. Soportados: properties, ini, env");
        }
        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            String ext = name.substring(dot + 1);
            if (ext.equals("properties") || ext.equals("ini") || ext.equals("env")) return ext;
        }
        throw new IllegalArgumentException("Extensión no reconocida ('" + name +
            "'). Indica el argumento 'format' (properties, ini, env)");
    }

    private static void checkSection(String format, String section) {
        if (section != null && !format.equals("ini"))
            throw new IllegalArgumentException("El argumento 'section' solo aplica al formato ini (formato: " + format + ")");
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static Path requireExists(Map<String, Object> args) {
        Path p = Path.of(req(args, "path"));
        if (!Files.exists(p)) throw new IllegalArgumentException("No existe: " + p);
        return p;
    }

    private static List<String> readLines(Path p) {
        try {
            return Files.readAllLines(p, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error leyendo " + p + ": " + e.getMessage());
        }
    }

    private static void writeLines(Path p, List<String> lines) {
        String text = String.join("\n", lines) + "\n";
        try {
            Files.writeString(p, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error escribiendo " + p + ": " + e.getMessage());
        }
    }

    private static String table(List<String> header, List<String[]> rows) {
        int cols = header.size();
        var widths = new int[cols];
        for (int c = 0; c < cols; c++) widths[c] = header.get(c).length();
        for (var r : rows)
            for (int c = 0; c < cols && c < r.length; c++)
                widths[c] = Math.max(widths[c], r[c].length());

        var sb = new StringBuilder();
        sb.append(String.join("  ", header)).append('\n');
        for (var r : rows) {
            for (int c = 0; c < cols; c++) {
                String cell = c < r.length ? r[c] : "";
                sb.append(cell);
                if (c < cols - 1) sb.append(" ".repeat(Math.max(2, widths[c] - cell.length() + 2)));
            }
            sb.append('\n');
        }
        return sb.toString().stripTrailing() + "\n";
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }

    private static String opt(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v == null ? null : v.toString();
    }
}
