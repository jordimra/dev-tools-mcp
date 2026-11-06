package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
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

/**
 * Herramienta de servicios de Windows (spec service), vía PowerShell
 * (Get-CimInstance Win32_Service / Start-Service / Stop-Service).
 *
 *   list  — nombre, nombre para mostrar, estado y tipo de arranque,
 *           filtros opcionales por estado o nombre, 200 entradas
 *   start — inicia un servicio y reporta el estado resultante
 *   stop  — para un servicio y reporta el estado resultante
 *
 * Alcance (spec): sin install/remove ni cambio de configuración.
 * Los estados se normalizan (RUNNING/STOPPED/…) aunque el SO devuelva
 * el locale (es/en).
 */
public class ServiceTool implements Tool {

    private static final int MAX_ENTRIES = 200;
    private static final long TIMEOUT_MS = 30_000;

    @Override
    public String name() { return "service"; }

    @Override
    public String description() {
        return "Servicios de Windows: listar (list, con nombre, estado y tipo de arranque; filtros " +
               "por state o name; 200 entradas), iniciar (start) y parar (stop) un servicio. " +
               "Sin acciones de instalación. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string", "enum", List.of("list", "start", "stop"),
                                "description", "Operación a realizar"),
                "name",   Map.of("type", "string",
                                "description", "Servicio: filtro (list) o nombre exacto (start, stop)"),
                "state",  Map.of("type", "string",
                                "description", "Filtro por estado (list): RUNNING o STOPPED"))),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "list"  -> list(args);
            case "start" -> startStop(args, true);
            case "stop"  -> startStop(args, false);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action
                + " (acciones disponibles: list, start, stop)");
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String list(Map<String, Object> args) {
        checkOs();
        String nameFilter = opt(args, "name");
        String stateFilter = opt(args, "state");
        if (stateFilter != null) {
            String norm = normalizeState(stateFilter);
            if (norm == null)
                throw new IllegalArgumentException("Estado inválido: '" + stateFilter
                    + "' (válidos: RUNNING, STOPPED)");
        }

        String ps = "Get-CimInstance Win32_Service | ForEach-Object {"
            + " \"$($_.Name)|$($_.DisplayName)|$($_.State)|$($_.StartMode)\"}";
        var r = powershell(ps);

        var rows = new ArrayList<String[]>();
        int running = 0, stopped = 0, other = 0;
        for (String line : r.stdout().split("\n", -1)) {
            String t = line.strip();
            if (t.isEmpty()) continue;
            String[] f = t.split("\\|", 4);
            if (f.length < 4) continue;
            String state = normalizeState(f[2]);
            switch (state) {
                case "RUNNING" -> running++;
                case "STOPPED" -> stopped++;
                default -> other++;
            }
            if (nameFilter != null && !f[0].toLowerCase(Locale.ROOT).contains(nameFilter.toLowerCase(Locale.ROOT)))
                continue;
            if (stateFilter != null && !state.equals(normalizeState(stateFilter)))
                continue;
            rows.add(new String[]{f[0], f[1], state, normalizeStartMode(f[3])});
        }

        if (rows.isEmpty())
            return "Ningún servicio coincide"
                + (nameFilter != null ? " con el nombre '" + nameFilter + "'" : "")
                + (stateFilter != null ? " en estado " + normalizeState(stateFilter) : "");

        int shown = Math.min(rows.size(), MAX_ENTRIES);
        var sb = new StringBuilder();
        sb.append(table(List.of("nombre", "display", "estado", "arranque"), rows.subList(0, shown)));
        sb.append(rows.size()).append(" servicio(s)");
        if (rows.size() > shown)
            sb.append(" (límite de ").append(MAX_ENTRIES).append(" entradas alcanzado)");
        sb.append("  [total: ").append(running).append(" en ejecución, ")
          .append(stopped).append(" parados, ").append(other).append(" otros]");
        return sb.toString().strip() + '\n';
    }

    private String startStop(Map<String, Object> args, boolean start) {
        checkOs();
        String name = req(args, "name");
        String verb = start ? "Start-Service" : "Stop-Service";

        String ps = verb + " -Name '" + psq(name) + "' -ErrorAction Stop; "
            + "(Get-CimInstance Win32_Service -Filter \"Name='" + psq(name) + "'\").State";
        var r = powershell(ps);

        if (!r.success()) {
            String err = r.stderr().strip();
            // PowerShell rompe las líneas de error: normaliza espacios para detectar patrones.
            String s = err.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (s.contains("denied") || s.contains("denegado")
                || s.contains("no se puede abrir el servicio") || s.contains("cannot open the service"))
                throw new IllegalArgumentException("No se pudo " + (start ? "iniciar" : "parar")
                    + " el servicio '" + name + "': acceso denegado (requiere privilegios de administrador)");
            if (s.contains("not found") || s.contains("no se encuentra") || s.contains("no existe"))
                throw new IllegalArgumentException("El servicio no existe: '" + name + "'");
            String first = err.isBlank() ? "(sin detalles)" : err.lines().findFirst().orElse(err);
            throw new IllegalArgumentException("No se pudo " + (start ? "iniciar" : "parar")
                + " el servicio '" + name + "': " + first);
        }

        String newState = normalizeState(r.stdout().strip());
        String expected = start ? "RUNNING" : "STOPPED";
        if (!expected.equals(newState))
            throw new IllegalArgumentException("El servicio '" + name + "' no quedó en estado "
                + expected + " (estado actual: " + (newState == null ? "desconocido" : newState) + ")");
        return "Servicio '" + name + "' " + (start ? "iniciado" : "parado") + " — estado: " + newState;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void checkOs() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"))
            throw new IllegalArgumentException("SO no soportado: los servicios de Windows requieren Windows");
    }

    /**
     * Ejecuta un script PowerShell escribiéndolo a un fichero temporal y
     * usando -File: evita los problemas de quoting de línea de comandos que
     * tiene ProcessBuilder de Java en Windows con espacios + comillas + $().
     */
    private static ExternalProcess.Result powershell(String script) {
        Path tmp;
        try {
            tmp = Files.createTempFile("svc-mcp", ".ps1");
            // BOM + UTF-8: Windows PowerShell 5.1 lee los .ps1 sin BOM como ANSI.
            byte[] bom = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
            byte[] content = script.getBytes(StandardCharsets.UTF_8);
            byte[] all = new byte[bom.length + content.length];
            System.arraycopy(bom, 0, all, 0, bom.length);
            System.arraycopy(content, 0, all, bom.length, content.length);
            Files.write(tmp, all);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo crear el script temporal: " + e.getMessage());
        }
        try {
            return ExternalProcess.run(
                List.of("powershell", "-NoProfile", "-NonInteractive", "-File", tmp.toString()),
                TIMEOUT_MS, null);
        } catch (IOException e) {
            throw new IllegalArgumentException("PowerShell no está disponible: " + e.getMessage());
        } finally {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
        }
    }

    /** RUNNING/STOPPED/PENDING (o null si no se reconoce), independientemente del locale. */
    private static String normalizeState(String s) {
        if (s == null) return null;
        String v = s.toLowerCase(Locale.ROOT);
        if (v.contains("running") || v.contains("ejecuc")) return "RUNNING";
        if (v.contains("stopped") || v.contains("detenid") || v.contains("parado")) return "STOPPED";
        if (v.contains("pending") || v.contains("pendiente")) return "PENDING";
        return null;
    }

    /** AUTO/MANUAL/DISABLED (o el valor original), independientemente del locale. */
    private static String normalizeStartMode(String s) {
        if (s == null) return "?";
        String v = s.toLowerCase(Locale.ROOT);
        if (v.contains("auto")) return "auto";
        if (v.contains("manual") || v.contains("demand")) return "manual";
        if (v.contains("disabled") || v.contains("deshabilitado")) return "disabled";
        return s;
    }

    /** Escapa comillas simples para interpolación en una cadena de PowerShell. */
    private static String psq(String s) {
        return s.replace("'", "''");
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
