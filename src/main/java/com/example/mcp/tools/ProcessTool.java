package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Herramienta de procesos de Windows (spec process), vía binarios del sistema:
 *   list  — tabla PID/nombre/memoria (tasklist CSV), filtro por nombre
 *           insensible a mayúsculas, 500 entradas
 *   kill  — terminación forzada por PID (taskkill /PID) o por nombre exacto
 *           (taskkill /IM, todas las instancias); error claro si el proceso
 *           no existe o no se puede terminar (acceso denegado)
 *   ports — puertos TCP en escucha con PID (netstat -ano -p TCP),
 *           filtro opcional por puerto, 500 entradas
 */
public class ProcessTool implements Tool {

    private static final int MAX_ENTRIES = 500;
    private static final long TIMEOUT_MS = 20_000;

    @Override
    public String name() { return "process"; }

    @Override
    public String description() {
        return "Procesos de Windows: listar (list, filtro por nombre, 500 entradas), terminar " +
               "por PID o nombre (kill) y puertos TCP en escucha (ports, filtro por puerto). " +
               "Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string", "enum", List.of("list", "kill", "ports"),
                                "description", "Operación a realizar"),
                "name",   Map.of("type", "string",
                                "description", "Nombre de proceso (list: filtro; kill: nombre exacto)"),
                "pid",    Map.of("type", "integer", "description", "PID del proceso (kill)"),
                "port",   Map.of("type", "integer", "description", "Puerto TCP (ports: filtro)"))),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "list"  -> list(args);
            case "kill"  -> kill(args);
            case "ports" -> ports(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String list(Map<String, Object> args) {
        String filter = opt(args, "name");
        var r = run(List.of("tasklist", "/FO", "CSV", "/NH"), "tasklist");

        var rows = new ArrayList<String[]>();
        for (String line : r.stdout().split("\n", -1)) {
            String t = line.strip();
            if (t.isEmpty()) continue;
            String[] f = csv(t);
            if (f.length < 5) continue;
            if (filter != null && !nameMatches(f[0], filter)) continue;
            rows.add(new String[]{f[1], f[0], f[4]});
        }

        if (rows.isEmpty())
            return filter == null ? "Sin procesos" : "Ningún proceso coincide con '" + filter + "'";

        int shown = Math.min(rows.size(), MAX_ENTRIES);
        var sb = new StringBuilder();
        sb.append(table(List.of("PID", "nombre", "memoria"), rows.subList(0, shown)));
        sb.append(rows.size()).append(" proceso(s)");
        if (rows.size() > shown)
            sb.append(" (límite de ").append(MAX_ENTRIES).append(" entradas alcanzado)");
        return sb.toString();
    }

    private String kill(Map<String, Object> args) {
        Integer pid = intOrNull(args, "pid");
        String name = opt(args, "name");
        if (pid == null && name == null)
            throw new IllegalArgumentException("Indica 'pid' o 'name' para terminar el proceso");
        if (pid != null && name != null)
            throw new IllegalArgumentException("Usa 'pid' o 'name', no ambos a la vez");

        if (pid != null) {
            if (pid <= 0) throw new IllegalArgumentException("PID inválido: " + pid);
            var r = run(List.of("taskkill", "/F", "/PID", String.valueOf(pid)), "taskkill");
            if (r.success()) return "Proceso terminado (PID " + pid + ")";
            if (r.exitCode() == 128 || notFound(r.stderr()))
                throw new IllegalArgumentException("El proceso no se encontró (PID " + pid + ")");
            throw killFailure("PID " + pid, r.stderr());
        }

        var r = run(List.of("taskkill", "/F", "/IM", name), "taskkill");
        if (r.success()) {
            String msg = r.stdout().strip();
            int n = countTerminated(msg);
            return "Proceso(s) terminado(s): " + name + (n > 0 ? " (" + n + " instancia(s))" : "");
        }
        if (r.exitCode() == 128 || notFound(r.stderr()))
            throw new IllegalArgumentException("No se encontró ningún proceso con el nombre '" + name + "'");
        throw killFailure("'" + name + "'", r.stderr());
    }

    private String ports(Map<String, Object> args) {
        Integer port = intOrNull(args, "port");
        if (port != null && (port < 1 || port > 65535))
            throw new IllegalArgumentException("Puerto inválido: " + port + " (rango 1-65535)");
        var r = run(List.of("netstat", "-ano", "-p", "TCP"), "netstat");

        var rows = new ArrayList<String[]>();
        for (String line : r.stdout().split("\n", -1)) {
            String t = line.strip();
            if (!t.regionMatches(true, 0, "TCP", 0, 3)) continue;
            String[] f = t.split("\\s+", 5);
            if (f.length < 5) continue;
            if (!listening(f[3])) continue;
            int localPort = portOf(f[1]);
            if (localPort < 0) continue;
            if (port != null && localPort != port) continue;
            rows.add(new String[]{String.valueOf(localPort), "TCP", f[3], f[4]});
        }

        if (rows.isEmpty())
            return port == null
                ? "Sin puertos TCP en escucha"
                : "El puerto " + port + " está libre (sin escucha)";

        int shown = Math.min(rows.size(), MAX_ENTRIES);
        var sb = new StringBuilder();
        sb.append(table(List.of("puerto", "proto", "estado", "PID"), rows.subList(0, shown)));
        sb.append(rows.size()).append(" puerto(s) en escucha");
        if (rows.size() > shown)
            sb.append(" (límite de ").append(MAX_ENTRIES).append(" entradas alcanzado)");
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static boolean nameMatches(String processName, String filter) {
        String p = processName.toLowerCase(Locale.ROOT);
        String f = filter.toLowerCase(Locale.ROOT);
        if (p.equals(f)) return true;
        if (p.endsWith(".exe") && p.substring(0, p.length() - 4).equals(f)) return true;
        return false;
    }

    private static boolean listening(String state) {
        String s = state.toLowerCase(Locale.ROOT);
        return s.equals("escuchando") || s.equals("listening");
    }

    /** Puerto local (última componente tras ':'), o -1. */
    private static int portOf(String localAddr) {
        int idx = localAddr.lastIndexOf(':');
        if (idx < 0 || idx == localAddr.length() - 1) return -1;
        try {
            return Integer.parseInt(localAddr.substring(idx + 1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean notFound(String stderr) {
        String s = stderr.toLowerCase(Locale.ROOT);
        return s.contains("no se encontró") || s.contains("not found") || s.contains("no existe");
    }

    private static int countTerminated(String msg) {
        String s = msg.toLowerCase(Locale.ROOT);
        if (s.contains("terminado") || s.contains("finalizado")) return 1;
        return 0;
    }

    private static IllegalArgumentException killFailure(String target, String stderr) {
        String all = stderr == null ? "" : stderr.strip();
        String s = all.toLowerCase(Locale.ROOT);
        if (s.contains("denegado") || s.contains("denied"))
            return new IllegalArgumentException("No se pudo terminar el proceso " + target +
                ": acceso denegado (el proceso puede ser del sistema o requerir otro nivel de privilegios)");
        String first = all.isBlank() ? "(sin detalles)" : all.lines().findFirst().orElse(all);
        return new IllegalArgumentException("No se pudo terminar el proceso " + target + ": " + first);
    }

    /** Analiza una línea CSV de tasklist ("a","b",…) con posibles comas dentro de comillas. */
    private static String[] csv(String line) {
        var out = new ArrayList<String>();
        var cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else inQuotes = false;
                } else cur.append(c);
            } else {
                if (c == '"') inQuotes = true;
                else if (c == ',') { out.add(cur.toString()); cur.setLength(0); }
                else cur.append(c);
            }
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }

    private static ExternalProcess.Result run(List<String> argv, String binario) {
        try {
            return ExternalProcess.run(argv, TIMEOUT_MS, null);
        } catch (IOException e) {
            throw new IllegalArgumentException(binario + " no está disponible: " + e.getMessage());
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

    private static Integer intOrNull(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) return null;
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(v.toString().strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Valor numérico inválido para '" + key + "': " + v);
        }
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
