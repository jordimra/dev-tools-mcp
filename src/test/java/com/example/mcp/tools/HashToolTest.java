package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta hash (spec hash). Vectores de referencia calculados de forma
 * independiente (.NET System.Security.Cryptography).
 */
class HashToolTest {

    private final HashTool tool = new HashTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("SHA-256 de 'hola' (vector de referencia)")
    void sha256KnownVector() {
        String out = tool.execute(Map.of(
            "action", "hash", "algorithm", "sha256", "text", "hola"));
        assertEquals("b221d9dbb083a7f33428d7c2a3c3198ae925614d70210e28716ccaa7cd4ddb79", out);
    }

    @Test
    @DisplayName("MD5 de 'hola' (vector de referencia)")
    void md5KnownVector() {
        String out = tool.execute(Map.of(
            "action", "hash", "algorithm", "MD5", "text", "hola"));
        assertEquals("4d186321c1a7f0f354b297e8914ab240", out);
    }

    @Test
    @DisplayName("hash de fichero idéntico al del texto equivalente")
    void hashFile() throws IOException {
        Path f = tmp.resolve("hola.txt");
        Files.write(f, "hola".getBytes(StandardCharsets.UTF_8));

        String out = tool.execute(Map.of(
            "action", "hash", "algorithm", "sha256", "path", f.toString()));
        assertEquals("b221d9dbb083a7f33428d7c2a3c3198ae925614d70210e28716ccaa7cd4ddb79", out);
    }

    @Test
    @DisplayName("fichero inexistente → error con la ruta")
    void fileNotExist() {
        Path missing = tmp.resolve("no-existe.txt");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "hash", "algorithm", "sha256", "path", missing.toString())));
        assertTrue(e.getMessage().contains("no-existe.txt"), e.getMessage());
    }

    @Test
    @DisplayName("algoritmo no soportado → error listando los soportados")
    void algorithmNotSupported() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "hash", "algorithm", "md4", "text", "hola")));
        assertTrue(e.getMessage().contains("md4"), e.getMessage());
        assertTrue(e.getMessage().contains("SHA-256"), e.getMessage());
    }

    @Test
    @DisplayName("HMAC-SHA256 clave 'k' sobre 'hola' (vector de referencia)")
    void hmacKnownVector() {
        String out = tool.execute(Map.of(
            "action", "hmac", "algorithm", "HmacSHA256", "key", "k", "text", "hola"));
        assertEquals("e3b409496f147c6a4ddb76add1750d9d63a8bbf752e745b81a0e23d5e0ede322", out);
    }

    @Test
    @DisplayName("HMAC sobre fichero")
    void hmacFile() throws IOException {
        Path f = tmp.resolve("hola.txt");
        Files.write(f, "hola".getBytes(StandardCharsets.UTF_8));

        String out = tool.execute(Map.of(
            "action", "hmac", "algorithm", "hmacsha256", "key", "k", "path", f.toString()));
        assertEquals("e3b409496f147c6a4ddb76add1750d9d63a8bbf752e745b81a0e23d5e0ede322", out);
    }

    @Test
    @DisplayName("HMAC sin clave → error indicando el argumento")
    void hmacMissingKey() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "hmac", "algorithm", "HmacSHA256", "text", "hola")));
        assertTrue(e.getMessage().contains("key"), e.getMessage());
    }
}
