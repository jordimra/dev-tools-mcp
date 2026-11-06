package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta git (spec git): operaciones sobre repositorios locales vía
 * binario `git` (design D2, helper ExternalProcess).
 *
 *   log    — historial acotado (20 por defecto, máx. 200) con aviso de límite
 *   blame  — líneas acotadas (20 por defecto, máx. 200) para un fichero
 *   diff   — working tree (o índice con staged:true), 2000 líneas
 *   status — cambios del working tree; "sin cambios" si está limpio
 *   branch — list | create | switch
 *   stash  — list | push | pop | drop
 *
 * Errores claros: ruta no-repo (con la ruta), binario git ausente,
 * rama/stash inexistentes.
 */
public class GitTool implements Tool {

    private static final long TIMEOUT_MS = 30_000;
    private static final int MAX_ENTRIES_HARD = 200;
    private static final int MAX_LINES = 2000;

    @Override
    public String name() { return "git"; }

    @Override
    public String description() {
        return "Git sobre repositorios locales: log (acotado), blame, diff, status, branch " +
               "(list/create/switch) y stash (list/push/pop/drop). Parámetros 'action' y 'path' " +
               "(directorio del repo).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",      Map.of("type", "string",
                                      "enum", List.of("log", "blame", "diff", "status", "branch", "stash"),
                                      "description", "Operación a realizar"),
                "path",        Map.of("type", "string", "description",
                                      "Directorio del repositorio (por defecto, el directorio del servidor)"),
                "max_entries", Map.of("type", "integer", "description",
                                      "Entradas de log/blame (por defecto 20, máximo 200)"),
                "file",        Map.of("type", "string", "description", "Fichero a blamear (blame)"),
                "staged",      Map.of("type", "boolean", "description",
                                      "Diferenciar el índice en vez del working tree (diff)"),
                "sub",         Map.of("type", "string",
                                      "enum", List.of("list", "create", "switch", "push", "pop", "drop"),
                                      "description", "Suboperación (branch: list|create|switch; stash: list|push|pop|drop)"),
                "name",        Map.of("type", "string", "description", "Nombre de rama (branch create/switch)"),
                "message",     Map.of("type", "string", "description", "Mensaje del stash (stash push, opcional)"))),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "log"    -> log(args);
            case "blame"  -> blame(args);
            case "diff"   -> diff(args);
            case "status" -> status(args);
            case "branch" -> branch(args);
            case "stash"  -> stash(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String log(Map<String, Object> args) {
        int n = clampEntries(intArg(args, "max_entries", 20));
        // Solicita n+1 para detectar si el historial es más largo (aviso de límite).
        var r = git(List.of("log", "-n", String.valueOf(n + 1), "--date=short",
            "--pretty=format:%h%x1f%an%x1f%ad%x1f%s"), args);

        var all = new ArrayList<String>();
        for (String line : r.stdout().split("\n", -1)) {
            if (line.isEmpty()) continue;
            String[] p = line.split("\u001f", -1);
            if (p.length == 4) all.add(String.join(" | ", p));
        }
        boolean truncated = all.size() > n;
        var shown = all.subList(0, Math.min(all.size(), n));

        var sb = new StringBuilder();
        sb.append("hash | autor | fecha | mensaje\n");
        for (String s : shown) sb.append(s).append('\n');
        sb.append(shown.size()).append(" entrada(s)");
        if (truncated)
            sb.append(" (límite de ").append(n).append(" alcanzado — máximo ").append(MAX_ENTRIES_HARD).append(")");
        return sb.toString();
    }

    private String blame(Map<String, Object> args) {
        String file = req(args, "file");
        int n = clampEntries(intArg(args, "max_entries", 20));
        var r = git(List.of("blame", "-L", "1-" + (n + 1), "--", file), args);
        var lines = new ArrayList<String>();
        for (String l : r.stdout().split("\n", -1)) if (!l.isBlank()) lines.add(l.strip());

        boolean truncated = lines.size() > n;
        var sb = new StringBuilder();
        for (String l : lines.subList(0, Math.min(lines.size(), n))) sb.append(l).append('\n');
        sb.append(lines.size() > n ? n : lines.size()).append(" línea(s)");
        if (truncated)
            sb.append(" (límite de ").append(n).append(" alcanzado — máximo ").append(MAX_ENTRIES_HARD).append(")");
        return sb.toString();
    }

    private String diff(Map<String, Object> args) {
        List<String> cmd = boolArg(args, "staged")
            ? List.of("diff", "--cached")
            : List.of("diff");
        var r = git(cmd, args);
        return diffOrStatus(r.stdout(), "Sin cambios pendientes (working tree limpio)");
    }

    private String status(Map<String, Object> args) {
        var r = git(List.of("status", "--porcelain=v1"), args);
        return diffOrStatus(r.stdout(), "Sin cambios pendientes: el árbol de trabajo está limpio");
    }

    private String branch(Map<String, Object> args) {
        String sub = subArg(args, "branch", List.of("list", "create", "switch"));
        return switch (sub) {
            case "list" -> {
                var r = git(List.of("branch", "--list"), args);
                String out = r.stdout().strip();
                yield out.isEmpty() ? "Sin ramas" : out;
            }
            case "create" -> {
                String name = req(args, "name");
                git(List.of("branch", name), args);
                yield "Rama creada: " + name;
            }
            case "switch" -> {
                String name = req(args, "name");
                git(List.of("switch", name), args);
                yield "Rama activa: " + name;
            }
            default -> throw new IllegalArgumentException("Suboperación desconocida: " + sub);
        };
    }

    private String stash(Map<String, Object> args) {
        String sub = subArg(args, "stash", List.of("list", "push", "pop", "drop"));
        return switch (sub) {
            case "list" -> {
                var r = git(List.of("stash", "list"), args);
                String out = r.stdout().strip();
                yield out.isEmpty() ? "No hay stashes" : out;
            }
            case "push" -> {
                var cmd = new ArrayList<String>(List.of("stash", "push"));
                if (opt(args, "message") != null) cmd.addAll(List.of("-m", req(args, "message")));
                git(cmd, args);
                yield "Stash creado";
            }
            case "pop" -> {
                if (stashListEmpty(args))
                    throw new IllegalArgumentException("No hay stashes en el repositorio");
                git(List.of("stash", "pop"), args);
                yield "Stash aplicado (pop)";
            }
            case "drop" -> {
                if (stashListEmpty(args))
                    throw new IllegalArgumentException("No hay stashes en el repositorio");
                git(List.of("stash", "drop"), args);
                yield "Stash eliminado (drop)";
            }
            default -> throw new IllegalArgumentException("Suboperación desconocida: " + sub);
        };
    }

    private boolean stashListEmpty(Map<String, Object> args) {
        var r = git(List.of("stash", "list"), args);
        return r.stdout().strip().isEmpty();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** Ejecuta un comando git contra el repo indicado (o el del servidor). */
    private ExternalProcess.Result git(List<String> cmd, Map<String, Object> args) {
        String repo = opt(args, "path");
        var argv = new ArrayList<String>(List.of("git"));
        if (repo != null) argv.addAll(List.of("-C", repo));
        argv.addAll(cmd);

        ExternalProcess.Result r;
        try {
            r = ExternalProcess.run(argv, TIMEOUT_MS, null);
        } catch (IOException e) {
            throw new IllegalArgumentException("git no está disponible en el PATH: " + e.getMessage());
        }
        if (r.timedOut()) {
            throw new IllegalArgumentException("El comando git tardó demasiado (" + (TIMEOUT_MS / 1000) + " s)");
        }
        if (!r.success()) {
            String err = r.stderr().strip();
            if (err.contains("not a git repository")) {
                throw new IllegalArgumentException("No es un repositorio git: "
                    + (repo != null ? repo : "el directorio actual"));
            }
            throw new IllegalArgumentException("Error de git (" + cmd.get(0) + "): exit " + r.exitCode()
                + (err.isEmpty() ? "" : " — " + err.lines().findFirst().orElse("")));
        }
        return r;
    }

    /** Salida de diff/status acotada a MAX_LINES, o mensaje de árbol limpio. */
    private static String diffOrStatus(String stdout, String cleanMessage) {
        var lines = new ArrayList<String>();
        for (String l : stdout.split("\n", -1)) if (!l.isEmpty()) lines.add(l);
        if (lines.isEmpty()) return cleanMessage;
        int shown = Math.min(lines.size(), MAX_LINES);
        var sb = new StringBuilder();
        for (int i = 0; i < shown; i++) sb.append(lines.get(i)).append('\n');
        if (lines.size() > shown)
            sb.append("(salida truncada a ").append(MAX_LINES).append(" líneas — límite alcanzado)\n");
        return sb.toString();
    }

    private static int clampEntries(int n) {
        if (n < 1) throw new IllegalArgumentException("max_entries debe ser ≥ 1");
        return Math.min(n, MAX_ENTRIES_HARD);
    }

    private static String subArg(Map<String, Object> args, String tool, List<String> allowed) {
        String sub = req(args, "sub");
        if (!allowed.contains(sub))
            throw new IllegalArgumentException("Suboperación inválida para " + tool + ": '" + sub +
                "'. Válidas: " + String.join("|", allowed));
        return sub;
    }

    private static boolean boolArg(Map<String, Object> args, String key) {
        return Boolean.TRUE.equals(args.get(key));
    }

    private static int intArg(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        return v instanceof Number num ? num.intValue() : def;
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
