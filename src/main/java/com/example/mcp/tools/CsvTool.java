package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Herramienta CSV (spec csv):
 *   read   — parsear (RFC 4180: comillas, saltos de línea dentro de comillas,
 *            delimitador configurable) con límite de filas
 *   filter — igualdad o regex sobre una columna nombrada (case-insensitive)
 *   write  — crear CSV a partir de filas, con cabecera opcional y flag overwrite
 *
 * UTF-8; salidas acotadas (500 filas por defecto).
 */
public class CsvTool implements Tool {

    private static final int MAX_ROWS_DEFAULT = 500;

    @Override
    public String name() { return "csv"; }

    @Override
    public String description() {
        return "CSV: leer (read), filtrar por columna (filter) y escribir (write) ficheros CSV " +
               "con comillas y delimitador configurables. UTF-8. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",   Map.of("type", "string", "enum", List.of("read", "filter", "write"),
                                   "description", "Operación a realizar"),
                "path",     Map.of("type", "string", "description", "Ruta del fichero CSV"),
                "delimiter",Map.of("type", "string", "description", "Delimitador (por defecto ',')"),
                "max_rows", Map.of("type", "integer", "description", "Límite de filas (read; por defecto 500)"),
                "column",   Map.of("type", "string", "description", "Columna a filtrar (filter)"),
                "value",    Map.of("type", "string", "description", "Valor o regex de la condición (filter)"),
                "regex",    Map.of("type", "boolean", "description", "Tratar 'value' como regex (filter)"),
                "header",   Map.of("type", "array", "items", Map.of("type", "string"),
                                   "description", "Cabecera (write, opcional)"),
                "rows",     Map.of("type", "array", "description", "Filas (write; array de arrays de string)"),
                "overwrite",Map.of("type", "boolean", "description", "Sobrescribir si existe (write)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "read"   -> read(args);
            case "filter" -> filter(args);
            case "write"  -> write(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String read(Map<String, Object> args) {
        List<List<String>> all = parseFile(req(args, "path"), delimiter(args));
        int maxRows = intArg(args, "max_rows", MAX_ROWS_DEFAULT);

        boolean hasHeader = !all.isEmpty();
        List<String> header = hasHeader ? all.get(0) : List.of();
        List<List<String>> data = all.subList(Math.min(1, all.size()), all.size());

        int shown = Math.min(data.size(), maxRows);
        var out = new StringBuilder();
        if (hasHeader && !header.isEmpty()) {
            out.append(formatTable(header, data.subList(0, shown))).append('\n');
        }
        out.append(shown).append(" fila(s)");
        if (data.size() > shown)
            out.append(" (límite de ").append(maxRows).append(" filas alcanzado)");
        return out.toString();
    }

    private String filter(Map<String, Object> args) {
        String column = req(args, "column");
        String value  = req(args, "value");
        boolean regex = Boolean.TRUE.equals(args.get("regex"));

        List<List<String>> all = parseFile(req(args, "path"), delimiter(args));
        if (all.isEmpty()) throw new IllegalArgumentException("El CSV está vacío");

        List<String> header = all.get(0);
        List<List<String>> data = all.subList(1, all.size());

        int colIdx = -1;
        for (int i = 0; i < header.size(); i++)
            if (header.get(i).equalsIgnoreCase(column)) { colIdx = i; break; }
        if (colIdx == -1)
            throw new IllegalArgumentException("Columna no encontrada: '" + column +
                "'. Columnas disponibles: " + String.join(", ", header));

        List<List<String>> matched = new ArrayList<>();
        for (var row : data) {
            String cell = colIdx < row.size() ? row.get(colIdx) : "";
            boolean ok = regex
                ? Pattern.compile(value, Pattern.CASE_INSENSITIVE).matcher(cell).find()
                : cell.equalsIgnoreCase(value);
            if (ok) matched.add(row);
        }

        var out = new StringBuilder(formatTable(header, matched)).append('\n');
        out.append(matched.size()).append(" fila(s) coincidente(s) de ").append(data.size());
        return out.toString();
    }

    private String write(Map<String, Object> args) {
        Path p = Path.of(req(args, "path"));
        boolean overwrite = Boolean.TRUE.equals(args.get("overwrite"));
        if (Files.exists(p) && !overwrite)
            throw new IllegalArgumentException("El fichero ya existe: " + p +
                ". Usa overwrite:true para reemplazarlo");

        char d = delimiter(args);
        List<String> header = optList(args, "header");
        List<List<String>> rows = reqMatrix(args, "rows");

        var sb = new StringBuilder();
        if (header != null) sb.append(escapeRow(header, d)).append('\n');
        for (var row : rows) sb.append(escapeRow(row, d)).append('\n');

        try {
            if (p.getParent() != null) Files.createDirectories(p.getParent());
            Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error escribiendo " + p + ": " + e.getMessage());
        }

        return "Escrito: " + p + " (" + rows.size() + " fila(s)" +
            (header != null ? " + cabecera" : "") + ")";
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private List<List<String>> parseFile(String path, char delimiter) {
        Path p = Path.of(path);
        if (!Files.exists(p)) throw new IllegalArgumentException("No existe: " + p);
        String content;
        try {
            content = Files.readString(p, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error leyendo " + p + ": " + e.getMessage());
        }
        return parseCsv(content, delimiter);
    }

    /** Parser CSV RFC 4180: comillas, comas y saltos de línea dentro de comillas. */
    static List<List<String>> parseCsv(String content, char delimiter) {
        var rows = new ArrayList<List<String>>();
        var row = new ArrayList<String>();
        var field = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < content.length(); i++) {
            char c = content.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < content.length() && content.charAt(i + 1) == '"') {
                        field.append('"'); i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == delimiter) {
                row.add(field.toString()); field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                row.add(field.toString()); field.setLength(0);
                rows.add(row); row = new ArrayList<>();
            } else {
                field.append(c);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        return rows;
    }

    private static String escapeRow(List<String> row, char delimiter) {
        String d = String.valueOf(delimiter);
        var parts = new ArrayList<String>();
        for (String f : row) {
            if (f.contains(d) || f.contains("\"") || f.contains("\n") || f.contains("\r"))
                parts.add("\"" + f.replace("\"", "\"\"") + "\"");
            else parts.add(f);
        }
        return String.join(d, parts);
    }

    static String formatTable(List<String> header, List<List<String>> rows) {
        int cols = header.size();
        var widths = new int[cols];
        for (int c = 0; c < cols; c++) widths[c] = header.get(c).length();
        for (var r : rows)
            for (int c = 0; c < cols && c < r.size(); c++)
                widths[c] = Math.max(widths[c], r.get(c).length());

        var sb = new StringBuilder();
        sb.append(String.join("  ", header)).append('\n');
        for (var r : rows) {
            for (int c = 0; c < cols; c++) {
                String cell = c < r.size() ? r.get(c) : "";
                sb.append(cell);
                if (c < cols - 1)
                    sb.append(" ".repeat(Math.max(2, widths[c] - cell.length() + 2)));
            }
            sb.append('\n');
        }
        return sb.toString().strip();
    }

    private static char delimiter(Map<String, Object> args) {
        Object v = args.get("delimiter");
        String d = v == null ? "," : v.toString();
        if (d.length() != 1) throw new IllegalArgumentException("El delimitador debe ser un único carácter: '" + d + "'");
        return d.charAt(0);
    }

    @SuppressWarnings("unchecked")
    private static List<String> optList(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return v instanceof List<?> l ? (List<String>) l : null;
    }

    @SuppressWarnings("unchecked")
    private static List<List<String>> reqMatrix(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (!(v instanceof List<?> l))
            throw new IllegalArgumentException("Falta el argumento '" + key + "' (array de filas)");
        var out = new ArrayList<List<String>>();
        for (Object row : l) {
            if (!(row instanceof List<?> rl))
                throw new IllegalArgumentException("Cada fila de '" + key + "' debe ser un array");
            var r = new ArrayList<String>();
            for (Object cell : rl) r.add(String.valueOf(cell));
            out.add(r);
        }
        return out;
    }

    private static int intArg(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v instanceof Number n) return n.intValue();
        return def;
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
