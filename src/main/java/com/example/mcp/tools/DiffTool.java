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
 * Herramienta de diferencias (spec diff, design D6):
 *   compare — línea a línea (LCS): añadidas (+), eliminadas (-), sin cambios,
 *             acotado a 2000 líneas de diff con aviso
 *   patch   — diff unificado con contexto (3 por defecto) y cabeceras ---/+++
 *   apply   — aplica un patch unificado EXACTO (sin fuzzy); si no aplica,
 *             el fichero queda sin modificar y se responde con la posición del fallo
 *
 * Entradas por pares: (path_a | text_a) y (path_b | text_b).
 */
public class DiffTool implements Tool {

    private static final int MAX_DIFF_LINES  = 2000;
    private static final int MAX_INPUT_LINES = 3000; // cota de seguridad para la tabla LCS (short[][])
    private static final Pattern HUNK = Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@");

    private record Op(char type, String line) {}           // ' ' común, '-' solo A, '+' solo B
    private record PatchLine(char type, String text) {}    // ' ' contexto, 'D' eliminar, 'A' añadir
    private record HunkParsed(int oldStart, List<PatchLine> lines) {}

    @Override
    public String name() { return "diff"; }

    @Override
    public String description() {
        return "Diferencias entre dos ficheros o textos: comparar línea a línea (compare), " +
               "generar un patch unificado (patch) y aplicar un patch exacto (apply, sin fuzzy). " +
               "Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",  Map.of("type", "string", "enum", List.of("compare", "patch", "apply"),
                                 "description", "Operación a realizar"),
                "path_a",  Map.of("type", "string", "description", "Fichero A (compare, patch)"),
                "text_a",  Map.of("type", "string", "description", "Texto A (compare, patch; alternativa a path_a)"),
                "path_b",  Map.of("type", "string", "description", "Fichero B (compare, patch)"),
                "text_b",  Map.of("type", "string", "description", "Texto B (compare, patch; alternativa a path_b)"),
                "from",    Map.of("type", "string", "description", "Nombre de cabecera --- (patch)"),
                "to",      Map.of("type", "string", "description", "Nombre de cabecera +++ (patch)"),
                "context", Map.of("type", "integer", "description", "Líneas de contexto (patch; por defecto 3)"),
                "path",    Map.of("type", "string", "description", "Fichero sobre el que aplicar el patch (apply)"),
                "patch",   Map.of("type", "string", "description", "Patch unificado (apply)"))),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "compare" -> compare(args);
            case "patch"   -> patch(args);
            case "apply"   -> apply(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String compare(Map<String, Object> args) {
        List<String> a = resolveSide(args, "a");
        List<String> b = resolveSide(args, "b");
        List<Op> ops = lcsOps(a, b);

        long added   = ops.stream().filter(o -> o.type() == '+').count();
        long removed = ops.stream().filter(o -> o.type() == '-').count();
        long common  = ops.size() - added - removed;

        if (added == 0 && removed == 0)
            return "0 diferencias: las entradas son idénticas";

        var sb = new StringBuilder();
        int shown = (int) Math.min(ops.size(), MAX_DIFF_LINES);
        for (int k = 0; k < shown; k++)
            sb.append(ops.get(k).type()).append(' ').append(ops.get(k).line()).append('\n');
        if (ops.size() > shown)
            sb.append("\n(salida acotada: ").append(MAX_DIFF_LINES)
              .append(" líneas de diff — límite alcanzado)\n");
        sb.append(removed).append(" eliminada(s), ").append(added).append(" añadida(s), ")
          .append(common).append(" sin cambios");
        return sb.toString();
    }

    private String patch(Map<String, Object> args) {
        List<String> a = resolveSide(args, "a");
        List<String> b = resolveSide(args, "b");
        List<Op> ops = lcsOps(a, b);

        boolean changed = ops.stream().anyMatch(o -> o.type() != ' ');
        if (!changed) return "Sin diferencias: las entradas son idénticas (patch vacío)";

        int context = Math.max(0, intArg(args, "context", 3));
        List<int[]> ranges = buildHunkRanges(ops, context);

        String from = opt(args, "from");
        String to   = opt(args, "to");
        if (from == null) from = args.get("path_a") != null ? req(args, "path_a") : "a";
        if (to   == null) to   = args.get("path_b") != null ? req(args, "path_b") : "b";

        var sb = new StringBuilder();
        sb.append("--- ").append(from).append('\n');
        sb.append("+++ ").append(to).append('\n');

        // El gap entre hunks solo contiene líneas comunes: se cuenta en ambos lados.
        int oldBefore = 0, newBefore = 0, prevEnd = -1;
        for (int[] r : ranges) {
            int gap = r[0] - prevEnd - 1;
            oldBefore += gap;
            newBefore += gap;

            List<Op> hunk = ops.subList(r[0], r[1] + 1);
            int oldCount = 0, newCount = 0;
            for (Op op : hunk) {
                if (op.type() != '+') oldCount++;
                if (op.type() != '-') newCount++;
            }
            int oldStart = oldCount == 0 ? oldBefore : oldBefore + 1;
            int newStart = newCount == 0 ? newBefore : newBefore + 1;
            sb.append("@@ -").append(oldStart).append(',').append(oldCount)
              .append(" +").append(newStart).append(',').append(newCount).append(" @@\n");
            for (Op op : hunk) sb.append(op.type()).append(op.line()).append('\n');

            oldBefore += oldCount;
            newBefore += newCount;
            prevEnd = r[1];
        }
        return sb.toString();
    }

    private String apply(Map<String, Object> args) {
        Path p = Path.of(req(args, "path"));
        if (!Files.exists(p)) throw new IllegalArgumentException("No existe: " + p);
        String patchText = req(args, "patch");
        List<String> file = readLines(p);
        List<HunkParsed> hunks = parsePatch(patchText);
        if (hunks.isEmpty()) throw new IllegalArgumentException("El patch no contiene hunks aplicables");

        var result = new ArrayList<String>();
        int pos = 0;
        for (int k = 0; k < hunks.size(); k++) {
            HunkParsed h = hunks.get(k);
            var oldLines = new ArrayList<String>();
            for (var l : h.lines()) if (l.type() != 'A') oldLines.add(l.text());

            // Convención GNU: con oldCount=0, oldStart es la posición de inserción (0-based).
            int start = oldLines.isEmpty() ? h.oldStart() : h.oldStart() - 1;
            if (start < 0 || start + oldLines.size() > file.size()
                || !file.subList(start, start + oldLines.size()).equals(oldLines)) {
                throw new IllegalArgumentException("El patch no se aplica limpiamente: hunk " + (k + 1)
                    + " (línea " + h.oldStart() + "): el contexto no coincide con el fichero");
            }
            result.addAll(file.subList(pos, start));
            for (var l : h.lines()) if (l.type() != 'D') result.add(l.text());
            pos = start + oldLines.size();
        }
        result.addAll(file.subList(pos, file.size()));

        writeLines(p, result);
        return "Patch aplicado: " + hunks.size() + " hunk(s) en " + p;
    }

    // -------------------------------------------------------------------------
    // LCS (design D6, mismo enfoque que PdfTool.compare)
    // -------------------------------------------------------------------------

    private List<Op> lcsOps(List<String> a, List<String> b) {
        int n = a.size(), m = b.size();
        short[][] dp = new short[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                dp[i][j] = a.get(i).equals(b.get(j))
                    ? (short) (dp[i + 1][j + 1] + 1)
                    : (short) Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }
        var ops = new ArrayList<Op>(n + m);
        int i = 0, j = 0;
        while (i < n && j < m) {
            if (a.get(i).equals(b.get(j))) { ops.add(new Op(' ', a.get(i))); i++; j++; }
            else if (dp[i + 1][j] >= dp[i][j + 1]) { ops.add(new Op('-', a.get(i))); i++; }
            else { ops.add(new Op('+', b.get(j))); j++; }
        }
        while (i < n) ops.add(new Op('-', a.get(i++)));
        while (j < m) ops.add(new Op('+', b.get(j++)));
        return ops;
    }

    /** Rangos [from, to] (índices de ops) de cada hunk, con contexto y fusionando cercanas (≤ 2·context). */
    private static List<int[]> buildHunkRanges(List<Op> ops, int context) {
        var ranges = new ArrayList<int[]>();
        for (int k = 0; k < ops.size(); k++) {
            if (ops.get(k).type() == ' ') continue;
            if (!ranges.isEmpty() && k - ranges.get(ranges.size() - 1)[1] <= 2 * context)
                ranges.get(ranges.size() - 1)[1] = k;
            else ranges.add(new int[]{k, k});
        }
        var out = new ArrayList<int[]>();
        for (int[] r : ranges)
            out.add(new int[]{Math.max(0, r[0] - context), Math.min(ops.size() - 1, r[1] + context)});
        return out;
    }

    // -------------------------------------------------------------------------
    // Parseo de patch unificado
    // -------------------------------------------------------------------------

    private static List<HunkParsed> parsePatch(String text) {
        var hunks = new ArrayList<HunkParsed>();
        HunkParsed current = null;
        String normalized = text.replace("\r\n", "\n");
        if (normalized.endsWith("\n")) normalized = normalized.substring(0, normalized.length() - 1);
        for (String raw : normalized.split("\n", -1)) {
            var m = HUNK.matcher(raw);
            if (m.find()) {
                current = new HunkParsed(Integer.parseInt(m.group(1)), new ArrayList<>());
                hunks.add(current);
                continue;
            }
            if (current == null) continue; // cabeceras ---/+++ y líneas previas al primer hunk
            if (raw.isEmpty()) {
                current.lines().add(new PatchLine(' ', ""));
            } else {
                switch (raw.charAt(0)) {
                    case ' '  -> current.lines().add(new PatchLine(' ', raw.substring(1)));
                    case '-'  -> current.lines().add(new PatchLine('D', raw.substring(1)));
                    case '+'  -> current.lines().add(new PatchLine('A', raw.substring(1)));
                    case '\\' -> { /* "\ No newline at end of file": se tolera */ }
                    default   -> throw new IllegalArgumentException("Línea de patch no reconocida: '" + raw + "'");
                }
            }
        }
        return hunks;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private List<String> resolveSide(Map<String, Object> args, String side) {
        Object pathVal = args.get("path_" + side);
        Object textVal = args.get("text_" + side);
        if (pathVal != null && textVal != null)
            throw new IllegalArgumentException("Usa 'path_" + side + "' o 'text_" + side + "', no ambos a la vez");
        List<String> lines;
        if (pathVal != null) {
            Path p = Path.of(pathVal.toString());
            if (!Files.exists(p)) throw new IllegalArgumentException("No existe: " + p);
            lines = readLines(p);
        } else if (textVal != null) {
            String t = textVal.toString().replace("\r\n", "\n");
            if (t.endsWith("\n")) t = t.substring(0, t.length() - 1); // fin de línea final ≠ línea vacía
            lines = t.isEmpty() ? new ArrayList<>() : new ArrayList<>(List.of(t.split("\n", -1)));
        } else {
            throw new IllegalArgumentException("Falta el argumento 'path_" + side + "' o 'text_" + side + "'");
        }
        if (lines.size() > MAX_INPUT_LINES)
            throw new IllegalArgumentException("Entrada demasiado larga (" + lines.size() + " líneas; máximo "
                + MAX_INPUT_LINES + ")");
        return lines;
    }

    private static List<String> readLines(Path p) {
        try {
            return Files.readAllLines(p, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error leyendo " + p + ": " + e.getMessage());
        }
    }

    private static void writeLines(Path p, List<String> lines) {
        try {
            Files.writeString(p, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error escribiendo " + p + ": " + e.getMessage());
        }
    }

    private static int intArg(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        return v instanceof Number n ? n.intValue() : def;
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
