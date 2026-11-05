package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Herramienta MCP para ejecutar comandos del sistema en Windows.
 *
 * Operaciones ("action"):
 *   cmd         — ejecuta un comando con cmd.exe /c
 *   powershell  — ejecuta un script o comando con PowerShell
 *   run         — ejecuta un ejecutable directamente (sin shell)
 *
 * ADVERTENCIA: esta herramienta ejecuta comandos arbitrarios.
 * Úsala solo en entornos de desarrollo controlados.
 * Considera añadir una lista blanca de comandos permitidos si
 * el servidor va a estar expuesto a terceros.
 */
public class ShellTool implements Tool {

    private static final int DEFAULT_TIMEOUT_SEC = 30;
    private static final int MAX_TIMEOUT_SEC     = 300;
    private static final int MAX_OUTPUT_CHARS    = 50_000;

    @Override
    public String name() { return "shell"; }

    @Override
    public String description() {
        return "Ejecuta comandos del sistema en Windows: cmd.exe, PowerShell, o ejecutables " +
               "directos. Captura stdout y stderr. Parámetro 'action': cmd | powershell | run.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",      Map.of("type", "string",
                    "enum", List.of("cmd", "powershell", "run"),
                    "description", "Tipo de shell o ejecución"),
                "command",     Map.of("type", "string",
                    "description", "Comando o script a ejecutar"),
                "args",        Map.of("type", "array", "items", Map.of("type", "string"),
                    "description", "Argumentos adicionales (para action=run)"),
                "working_dir", Map.of("type", "string",
                    "description", "Directorio de trabajo (por defecto el CWD del servidor)"),
                "timeout",     Map.of("type", "integer",
                    "description", "Timeout en segundos (por defecto " + DEFAULT_TIMEOUT_SEC + ", máx " + MAX_TIMEOUT_SEC + ")"),
                "encoding",    Map.of("type", "string",
                    "description", "Encoding de la salida (por defecto windows-1252 en Windows, UTF-8 en otros)"),
                "env",         Map.of("type", "object",
                    "description", "Variables de entorno adicionales a inyectar"),
                "merge_stderr",Map.of("type", "boolean",
                    "description", "Mezclar stderr con stdout (por defecto true)")
            )),
            "required", List.of("action", "command")
        );
    }

    @Override
    @SuppressWarnings("unchecked")
    public String execute(Map<String, Object> args) {
        String action  = req(args, "action");
        String command = req(args, "command");
        int timeout    = Math.min(num(args, "timeout", DEFAULT_TIMEOUT_SEC), MAX_TIMEOUT_SEC);
        boolean merge  = bool(args, "merge_stderr", true);
        String workDir = (String) args.get("working_dir");
        Map<String, String> extraEnv = args.containsKey("env")
            ? (Map<String, String>) args.get("env")
            : Map.of();

        List<String> cmdLine = buildCommand(action, command, args);

        return runProcess(cmdLine, workDir, timeout, merge, extraEnv, charset(args));
    }

    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private List<String> buildCommand(String action, String command, Map<String, Object> args) {
        return switch (action) {
            case "cmd" -> List.of("cmd.exe", "/c", command);

            case "powershell" -> List.of(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy", "Bypass",
                "-Command", command
            );

            case "run" -> {
                List<String> parts = new ArrayList<>();
                parts.add(command);
                Object rawArgs = args.get("args");
                if (rawArgs instanceof List<?> list) {
                    for (Object a : list) parts.add(a.toString());
                }
                yield parts;
            }

            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    private String runProcess(List<String> cmd, String workDir, int timeoutSec,
                              boolean mergeStderr, Map<String, String> extraEnv,
                              Charset charset) {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(mergeStderr);

        if (workDir != null) {
            Path wd = Path.of(workDir);
            if (!Files.isDirectory(wd)) throw new RuntimeException("working_dir no existe: " + workDir);
            pb.directory(wd.toFile());
        }

        // Añadir variables de entorno extra
        if (!extraEnv.isEmpty()) pb.environment().putAll(extraEnv);

        long start = System.currentTimeMillis();
        Process process;
        try {
            process = pb.start();
        } catch (IOException e) {
            throw new RuntimeException("No se pudo lanzar el proceso: " + e.getMessage() +
                "\nComando: " + String.join(" ", cmd));
        }

        // Leer stdout en hilo separado para evitar deadlock con buffers llenos
        StringBuilder stdout = new StringBuilder();
        StringBuilder stderr = new StringBuilder();

        Thread outReader = startReader(process.getInputStream(), stdout, charset);
        Thread errReader = mergeStderr ? null : startReader(process.getErrorStream(), stderr, charset);

        boolean finished;
        try {
            finished = process.waitFor(timeoutSec, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new RuntimeException("Proceso interrumpido.");
        }

        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Timeout: el proceso no terminó en " + timeoutSec + "s.\n" +
                "Salida parcial:\n" + truncate(stdout.toString()));
        }

        try { outReader.join(2000); } catch (InterruptedException ignored) {}
        if (errReader != null) try { errReader.join(2000); } catch (InterruptedException ignored) {}

        int exitCode = process.exitValue();
        long elapsed = System.currentTimeMillis() - start;

        StringBuilder result = new StringBuilder();
        result.append("Exit code: ").append(exitCode)
              .append("  (").append(elapsed).append(" ms)\n");

        String out = stdout.toString();
        if (!out.isEmpty()) {
            result.append("\n--- stdout ---\n").append(truncate(out));
        }
        if (!mergeStderr && !stderr.toString().isEmpty()) {
            result.append("\n--- stderr ---\n").append(truncate(stderr.toString()));
        }
        if (out.isEmpty() && (mergeStderr || stderr.toString().isEmpty())) {
            result.append("\n(sin salida)");
        }

        return result.toString().stripTrailing();
    }

    private Thread startReader(InputStream is, StringBuilder sb, Charset cs) {
        Thread t = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, cs))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line).append("\n");
                    if (sb.length() > MAX_OUTPUT_CHARS * 2) break; // cortar antes del truncado
                }
            } catch (IOException ignored) {}
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private String truncate(String s) {
        if (s.length() <= MAX_OUTPUT_CHARS) return s;
        return s.substring(0, MAX_OUTPUT_CHARS) +
               "\n\n... [salida truncada a " + MAX_OUTPUT_CHARS + " caracteres]";
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }

    private boolean bool(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }

    private int num(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v == null) return def;
        return ((Number) v).intValue();
    }

    private Charset charset(Map<String, Object> args) {
        Object v = args.get("encoding");
        if (v != null) {
            try { return Charset.forName(v.toString()); }
            catch (Exception ignored) {}
        }
        // Windows usa cp1252 / cp850 en la consola según el sistema
        // Si hay chcp activo devolverá el correcto; para la mayoría de casos
        // en entornos de desarrollo con UTF-8 configurado, UTF-8 es mejor.
        String osName = System.getProperty("os.name", "").toLowerCase();
        if (osName.contains("win")) {
            try { return Charset.forName("windows-1252"); }
            catch (Exception ignored) {}
        }
        return StandardCharsets.UTF_8;
    }
}
