package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta de codificaciones (spec encoding):
 *   base64  — codificar/decodificar texto o fichero
 *   url     — codificar/decodificar texto (URLEncoder/URLDecoder, UTF-8)
 *   hex     — codificar/decodificar texto o fichero
 *   charset — convertir texto o fichero entre charsets (p. ej. windows-1252 → UTF-8)
 *
 * Las salidas se acotan a 50 000 caracteres con aviso de truncamiento.
 */
public class EncodingTool implements Tool {

    private static final int MAX_OUTPUT = 50_000;

    @Override
    public String name() { return "encoding"; }

    @Override
    public String description() {
        return "Codificaciones: Base64, URL, hexadecimal (texto o fichero) y conversión entre " +
               "charsets (p. ej. windows-1252 → UTF-8). Parámetros: action (base64|url|hex|charset), " +
               "op (encode|decode), text o path, y from/to para charset. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action", Map.of("type", "string", "enum", List.of("base64", "url", "hex", "charset"),
                                 "description", "Operación a realizar"),
                "op",     Map.of("type", "string", "enum", List.of("encode", "decode"),
                                 "description", "Dirección de la codificación (base64, url, hex)"),
                "text",   Map.of("type", "string", "description", "Texto de entrada o salida codificada"),
                "path",   Map.of("type", "string", "description", "Ruta de fichero (base64, hex, charset)"),
                "from",   Map.of("type", "string", "description", "Charset origen (charset), p. ej. windows-1252"),
                "to",     Map.of("type", "string", "description", "Charset destino (charset), p. ej. UTF-8")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "base64"  -> base64(args);
            case "url"     -> url(args);
            case "hex"     -> hex(args);
            case "charset" -> charset(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String base64(Map<String, Object> args) {
        String op = mode(args);
        if (op.equals("encode")) {
            return truncate(Base64.getEncoder().encodeToString(inputBytes(args)));
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(req(args, "text")), StandardCharsets.UTF_8);
            return truncate(decoded);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Base64 inválido: " + e.getMessage());
        }
    }

    private String url(Map<String, Object> args) {
        String text = req(args, "text");
        String op = mode(args);
        try {
            return op.equals("encode")
                ? truncate(URLEncoder.encode(text, StandardCharsets.UTF_8))
                : truncate(URLDecoder.decode(text, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Error de URL " + op + ": " + e.getMessage());
        }
    }

    private String hex(Map<String, Object> args) {
        String op = mode(args);
        if (op.equals("encode")) {
            return truncate(toHex(inputBytes(args)));
        }
        return truncate(new String(fromHex(req(args, "text")), StandardCharsets.UTF_8));
    }

    private String charset(Map<String, Object> args) {
        String fromName = req(args, "from");
        String toName   = req(args, "to");
        Charset from = supportedCharset(fromName);
        Charset to   = supportedCharset(toName);

        String logical;
        if (args.get("path") != null) {
            Path p = Path.of(req(args, "path"));
            byte[] raw;
            try {
                raw = Files.readAllBytes(p);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo leer el fichero: " + p);
            }
            logical = strictDecode(raw, from);
        } else {
            logical = req(args, "text");
        }
        return truncate(logical) + "\n\n(charsets: " + fromName + " → " + toName + ")";
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static String mode(Map<String, Object> args) {
        String op = req(args, "op");
        if (!op.equalsIgnoreCase("encode") && !op.equalsIgnoreCase("decode"))
            throw new IllegalArgumentException("op inválido: '" + op + "'. Valores: encode, decode");
        return op.toLowerCase();
    }

    /** Entrada por texto o por fichero (bytes). */
    private static byte[] inputBytes(Map<String, Object> args) {
        if (args.get("path") != null) {
            Path p = Path.of(req(args, "path"));
            try {
                return Files.readAllBytes(p);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo leer el fichero: " + p);
            }
        }
        return req(args, "text").getBytes(StandardCharsets.UTF_8);
    }

    private static Charset supportedCharset(String name) {
        try {
            return Charset.forName(name);
        } catch (IllegalCharsetNameException | UnsupportedCharsetException e) {
            throw new IllegalArgumentException("Charset no soportado por el JVM: '" + name + "'");
        }
    }

    /** Decodifica con error estricto (secuencia no válida → IllegalArgumentException). */
    private static String strictDecode(byte[] raw, Charset cs) {
        var decoder = cs.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(raw)).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException(
                "Secuencia de bytes no válida en el charset '" + cs.name() + "': " + e.getMessage());
        }
    }

    private static String toHex(byte[] bytes) {
        var sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] fromHex(String hex) {
        String h = hex.trim();
        if (h.length() % 2 != 0) throw new IllegalArgumentException("hex inválido: longitud impar");
        if (!h.matches("[0-9a-fA-F]+")) throw new IllegalArgumentException("hex inválido: caracteres no válidos");
        byte[] out = new byte[h.length() / 2];
        for (int i = 0; i < out.length; i++)
            out[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    private static String truncate(String s) {
        if (s.length() <= MAX_OUTPUT) return s;
        return s.substring(0, MAX_OUTPUT) +
            "\n\n(salida truncada a " + MAX_OUTPUT + " caracteres — límite alcanzado)";
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
