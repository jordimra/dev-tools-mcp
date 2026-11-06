package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import com.example.mcp.Tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Herramienta de portapapeles (spec clipboard), vía PowerShell
 * (-NoProfile -NonInteractive, design D8).
 *
 *   get — contenido de texto del portapapeles, acotado a 100 000 caracteres;
 *         "vacío" si no hay texto; error si solo hay contenido no textual
 *   set — reemplaza el portapapeles con el texto de 'text' y reporta el
 *         número de caracteres escritos
 *
 * El texto transita por un fichero temporal UTF-8 (lección D-04: evitar
 * mojibake por codificación de consola) y se elimina en finally.
 */
public class ClipboardTool implements Tool {

    private static final int MAX_CHARS = 100_000;
    private static final long TIMEOUT_MS = 15_000;

    @Override
    public String name() { return "clipboard"; }

    @Override
    public String description() {
        return "Portapapeles de Windows: leer el texto (get, acotado a 100 000 caracteres) y " +
               "escribirlo (set, reporta caracteres). Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string", "enum", List.of("get", "set"),
                                "description", "Operación a realizar"),
                "text",   Map.of("type", "string",
                                "description", "Texto a copiar al portapapeles (set)"))),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "get" -> get();
            case "set" -> set(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String get() {
        checkOs();
        Path tmp = createTemp();
        try {
            var r = powershell("Get-Clipboard -Raw | Out-File -LiteralPath '" + psq(tmp) + "' -Encoding utf8");
            if (!r.success())
                throw clipboardError(r.stderr(), "leyendo");

            String text = Files.readString(tmp, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) text = text.substring(1); // BOM de Out-File utf8
            if (text.isEmpty()) return "Portapapeles vacío (sin contenido de texto)";
            return truncate(text, MAX_CHARS);
        } catch (IOException e) {
            throw new IllegalArgumentException("Error leyendo el portapapeles: " + e.getMessage());
        } finally {
            deleteQuietly(tmp);
        }
    }

    private String set(Map<String, Object> args) {
        checkOs();
        String text = req(args, "text");
        Path tmp = createTemp();
        try {
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            var r = powershell("Set-Clipboard -Value (Get-Content -Raw -LiteralPath '" + psq(tmp) + "' -Encoding UTF8)");
            if (!r.success())
                throw new IllegalArgumentException("Error escribiendo el portapapeles: " + firstLine(r.stderr()));
            return "Portapapeles actualizado: " + text.length() + " carácter(es) escrito(s)";
        } catch (IOException e) {
            throw new IllegalArgumentException("Error preparando el texto: " + e.getMessage());
        } finally {
            deleteQuietly(tmp);
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void checkOs() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"))
            throw new IllegalArgumentException("SO no soportado: el portapapeles de texto requiere Windows");
    }

    private static ExternalProcess.Result powershell(String command) {
        try {
            return ExternalProcess.run(
                List.of("powershell", "-NoProfile", "-NonInteractive", "-Command", command),
                TIMEOUT_MS, null);
        } catch (IOException e) {
            throw new IllegalArgumentException("PowerShell no está disponible: " + e.getMessage());
        }
    }

    /** Convierte stderr de Get-Clipboard en un error claro. */
    private static IllegalArgumentException clipboardError(String stderr, String verbo) {
        String err = stderr.strip();
        if (err.contains("does not contain any text") || err.toLowerCase(Locale.ROOT).contains("no text data"))
            return new IllegalArgumentException("El contenido del portapapeles no es texto " +
                "(solo hay datos no textuales, p. ej. una imagen)");
        return new IllegalArgumentException("Error " + verbo + " el portapapeles: " + firstLine(err));
    }

    private static Path createTemp() {
        try {
            return Files.createTempFile("clipboard-mcp", ".txt");
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo crear el fichero temporal: " + e.getMessage());
        }
    }

    private static void deleteQuietly(Path p) {
        if (p != null) try { Files.deleteIfExists(p); } catch (IOException ignored) {}
    }

    /** Escapa comillas simples para interpolación en una cadena de PowerShell. */
    private static String psq(Path p) {
        return p.toString().replace("'", "''");
    }

    private static String firstLine(String s) {
        if (s == null || s.isBlank()) return "(sin detalles)";
        return s.lines().findFirst().orElse(s.strip());
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) return s;
        return s.substring(0, max) + "\n\n[contenido truncado: " + (s.length() - max)
            + " caracteres omitidos — límite de " + max + " alcanzado]";
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
