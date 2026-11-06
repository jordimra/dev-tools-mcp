package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Herramienta de registro de Windows (spec registry) — SOLO LECTURA
 * (decisión de alcance: no expone set/write/delete).
 *
 *   list — subclaves y valores (nombre, tipo, datos) de la clave,
 *          200 entradas y 200 caracteres por valor, con avisos
 *   get  — tipo y datos COMPLETOS de un valor de la clave;
 *          error claro si la clave o el valor no existen
 *
 * Vía `reg query` (design D8, binario de Windows).
 */
public class RegistryTool implements Tool {

    private static final int MAX_ENTRIES = 200;
    private static final int MAX_VALUE_CHARS = 200;
    private static final long TIMEOUT_MS = 15_000;
    private static final Pattern VALUE = Pattern.compile("\\s(REG_[A-Z0-9]+)\\s");

    @Override
    public String name() { return "registry"; }

    @Override
    public String description() {
        return "Registro de Windows (SOLO LECTURA, sin acciones de escritura): listar subclaves y " +
               "valores de una clave (list, 200 entradas, datos a 200 caracteres) y leer un valor " +
               "con tipo y datos completos (get). Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string", "enum", List.of("list", "get"),
                                "description", "Operación a realizar (solo lectura)"),
                "path",   Map.of("type", "string",
                                "description", "Clave del registro, p. ej. HKLM\\SOFTWARE\\MiApp"),
                "name",   Map.of("type", "string",
                                "description", "Nombre del valor (get; '(Default)' para el valor predeterminado)"))),
            "required", List.of("action", "path")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "list" -> list(args);
            case "get"  -> get(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action
                + " (acciones disponibles: list, get — solo lectura)");
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String list(Map<String, Object> args) {
        checkOs();
        String path = req(args, "path");
        var r = regQuery(List.of(path));

        var subkeys = new ArrayList<String>();
        var values = new ArrayList<String[]>();   // {nombre, tipo, datos}
        boolean headerSkipped = false;
        for (String line : r.stdout().split("\n", -1)) {
            String t = line.strip();
            if (t.isEmpty()) continue;
            if (!headerSkipped) { headerSkipped = true; continue; } // 1ª línea = clave consultada
            Matcher m = VALUE.matcher(t);
            if (m.find()) {
                String name = t.substring(0, m.start()).strip();
                String type = m.group(1);
                String data = t.substring(m.end()).strip();
                values.add(new String[]{name.isEmpty() ? "(Default)" : name, type, truncateValue(data)});
            } else {
                subkeys.add(t);
            }
        }

        int total = subkeys.size() + values.size();
        if (total == 0)
            throw new IllegalArgumentException("La clave existe pero no contiene subclaves ni valores: " + path);

        var sb = new StringBuilder();
        sb.append("Clave: ").append(path).append('\n');

        int shownSub = Math.min(subkeys.size(), MAX_ENTRIES);
        sb.append("Subclaves (").append(shownSub).append("):\n");
        for (int i = 0; i < shownSub; i++) sb.append("- ").append(subkeys.get(i)).append('\n');
        if (subkeys.size() > shownSub)
            sb.append("(subclaves truncadas: límite de ").append(MAX_ENTRIES).append(" alcanzado)\n");

        int shownVal = Math.min(values.size(), MAX_ENTRIES);
        if (shownVal > 0) {
            sb.append("Valores (").append(shownVal).append("):\n");
            for (int i = 0; i < shownVal; i++) {
                String[] v = values.get(i);
                sb.append("- ").append(v[0]).append("  [").append(v[1]).append("]  ").append(v[2]).append('\n');
            }
            if (values.size() > shownVal)
                sb.append("(valores truncados: límite de ").append(MAX_ENTRIES).append(" alcanzado)\n");
        }

        sb.append(subkeys.size()).append(" subclave(s), ").append(values.size()).append(" valor(es)");
        if (total > MAX_ENTRIES)
            sb.append(" (salida truncada: límite de ").append(MAX_ENTRIES).append(" entradas alcanzado)");
        return sb.toString().strip() + '\n';
    }

    private String get(Map<String, Object> args) {
        checkOs();
        String path = req(args, "path");
        String name = req(args, "name");
        var r = regQuery(List.of(path, "/v", name));

        if (!r.success())
            throw new IllegalArgumentException("No existe el valor '" + name + "' en la clave: " + path
                + " — " + firstLine(r.stderr()));

        for (String line : r.stdout().split("\n", -1)) {
            String t = line.strip();
            if (t.isEmpty()) continue;
            Matcher m = VALUE.matcher(t);
            if (m.find()) {
                String type = m.group(1);
                String data = t.substring(m.end()).strip();
                return "Clave: " + path + "\nValor: " + name + "\nTipo: " + type + "\nDatos: " + data;
            }
        }
        throw new IllegalArgumentException("No existe el valor '" + name + "' en la clave: " + path);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void checkOs() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"))
            throw new IllegalArgumentException("SO no soportado: el registro de Windows requiere Windows");
    }

    private static ExternalProcess.Result regQuery(List<String> tail) {
        var argv = new ArrayList<String>(List.of("reg", "query"));
        argv.addAll(tail);
        try {
            var r = ExternalProcess.run(argv, TIMEOUT_MS, null);
            if (!r.success() && isNotFound(r.stderr())) {
                throw new IllegalArgumentException("No existe la clave o el valor del registro: "
                    + String.join(" ", tail));
            }
            if (!r.success())
                throw new IllegalArgumentException("Error de reg query: " + firstLine(r.stderr()));
            return r;
        } catch (IOException e) {
            throw new IllegalArgumentException("reg no está disponible: " + e.getMessage());
        }
    }

    private static boolean isNotFound(String stderr) {
        String s = stderr.toLowerCase(Locale.ROOT);
        return s.contains("no ha podido encontrar") || s.contains("not found")
            || s.contains("no existe") || s.contains("does not exist");
    }

    private static String truncateValue(String data) {
        if (data.length() <= MAX_VALUE_CHARS) return data;
        return data.substring(0, MAX_VALUE_CHARS) + "… (truncado: límite de " + MAX_VALUE_CHARS + " caracteres)";
    }

    private static String firstLine(String s) {
        if (s == null || s.isBlank()) return "(sin detalles)";
        return s.lines().findFirst().orElse(s.strip());
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
