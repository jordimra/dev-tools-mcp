package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Herramienta de hashing (spec hash):
 *   hash — MD5, SHA-1, SHA-256 de texto o fichero (streaming, sin límite de tamaño)
 *   hmac — HmacSHA1, HmacSHA256, HmacSHA512 de texto o fichero con clave
 *
 * Los digests se devuelven en hexadecimal minúsculo.
 */
public class HashTool implements Tool {

    private static final List<String> DIGESTS = List.of("MD5", "SHA-1", "SHA-256");
    private static final List<String> MACS    = List.of("HmacSHA1", "HmacSHA256", "HmacSHA512");

    @Override
    public String name() { return "hash"; }

    @Override
    public String description() {
        return "Hashing criptográfico: MD5, SHA-1, SHA-256 (hash) y HMAC (HmacSHA1/256/512) sobre " +
               "texto o fichero. Devuelve el digest en hexadecimal minúsculo. Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",    Map.of("type", "string", "enum", List.of("hash", "hmac"),
                                    "description", "Operación a realizar"),
                "algorithm", Map.of("type", "string",
                                    "description", "Algoritmo: hash → MD5, SHA-1, SHA-256 · hmac → HmacSHA1, HmacSHA256, HmacSHA512"),
                "text",      Map.of("type", "string", "description", "Texto a hashear (alternativa a 'path')"),
                "path",      Map.of("type", "string", "description", "Ruta del fichero a hashear"),
                "key",       Map.of("type", "string", "description", "Clave del HMAC (obligatoria para hmac)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "hash" -> hash(args);
            case "hmac" -> hmac(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String hash(Map<String, Object> args) {
        String algo = normalize(req(args, "algorithm"), DIGESTS, "MD5, SHA-1, SHA-256");
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            updateFromInput(args, md::update);
            return toHex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalArgumentException("Algoritmo no disponible en el JVM: " + algo);
        }
    }

    private String hmac(Map<String, Object> args) {
        String algo = normalize(req(args, "algorithm"), MACS, "HmacSHA1, HmacSHA256, HmacSHA512");
        String key  = req(args, "key");

        Mac mac;
        try {
            mac = Mac.getInstance(algo);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), algo));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalArgumentException("Algoritmo no disponible en el JVM: " + algo);
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalArgumentException("Clave inválida para " + algo + ": " + e.getMessage());
        }
        updateFromInput(args, mac::update);
        return toHex(mac.doFinal());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /** Interfaz común de MessageDigest y Mac (mismo método de 3 argumentos). */
    private interface Updater { void update(byte[] buf, int off, int len); }

    /** Aplica texto o fichero (streaming) al digest/Mac indicado. */
    private static void updateFromInput(Map<String, Object> args, Updater sink) {
        if (args.get("path") != null) {
            Path p = Path.of(req(args, "path"));
            if (!Files.exists(p)) throw new IllegalArgumentException("El fichero no existe: " + p);
            try (InputStream in = Files.newInputStream(p)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) sink.update(buf, 0, n);
            } catch (IOException e) {
                throw new IllegalArgumentException("Error leyendo el fichero " + p + ": " + e.getMessage());
            }
            return;
        }
        byte[] data = req(args, "text").getBytes(StandardCharsets.UTF_8);
        sink.update(data, 0, data.length);
    }

    /**
     * Normaliza el nombre del algoritmo (insensible a mayúsculas y guiones):
     * sha256 → SHA-256, hmacsha256 → HmacSHA256, etc.
     */
    private static String normalize(String raw, List<String> allowed, String listMsg) {
        String r = raw.trim().toUpperCase().replace("-", "");
        String canonical = switch (r) {
            case "MD5"        -> "MD5";
            case "SHA1"       -> "SHA-1";
            case "SHA256"     -> "SHA-256";
            case "HMACSHA1"   -> "HmacSHA1";
            case "HMACSHA256" -> "HmacSHA256";
            case "HMACSHA512" -> "HmacSHA512";
            default -> null;
        };
        if (canonical == null || !allowed.contains(canonical))
            throw new IllegalArgumentException("Algoritmo no soportado: '" + raw + "'. Soportados: " + listMsg);
        return canonical;
    }

    private static String toHex(byte[] bytes) {
        var sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
