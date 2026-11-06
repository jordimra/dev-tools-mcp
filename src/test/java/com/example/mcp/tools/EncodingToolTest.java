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
 * Herramienta encoding (spec encoding). Fixtures sintéticos; sin datos reales.
 */
class EncodingToolTest {

    private final EncodingTool tool = new EncodingTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("base64: round-trip con acentos")
    void base64RoundTrip() {
        String original = "hola áéíóú ñ";
        String encoded = tool.execute(Map.of(
            "action", "base64", "op", "encode", "text", original));
        String decoded = tool.execute(Map.of(
            "action", "base64", "op", "decode", "text", encoded));
        assertEquals(original, decoded);
    }

    @Test
    @DisplayName("base64: decodificación de entrada inválida → error")
    void base64Invalid() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "base64", "op", "decode", "text", "!!!no-base64!!!")));
        assertTrue(e.getMessage().contains("Base64"), e.getMessage());
    }

    @Test
    @DisplayName("base64: sobre fichero (round-trip)")
    void base64File() throws IOException {
        Path f = tmp.resolve("datos.bin");
        byte[] payload = "contenido áéí".getBytes(StandardCharsets.UTF_8);
        Files.write(f, payload);

        String encoded = tool.execute(Map.of("action", "base64", "op", "encode", "path", f.toString()));
        String decoded = tool.execute(Map.of("action", "base64", "op", "decode", "text", encoded));
        assertEquals("contenido áéí", decoded);
    }

    @Test
    @DisplayName("url: round-trip encode/decode")
    void urlRoundTrip() {
        String original = "hola mundo/ñ & más";
        String encoded = tool.execute(Map.of(
            "action", "url", "op", "encode", "text", original));
        assertTrue(encoded.contains("%2F") || encoded.contains("+"), encoded);
        String decoded = tool.execute(Map.of(
            "action", "url", "op", "decode", "text", encoded));
        assertEquals(original, decoded);
    }

    @Test
    @DisplayName("hex: codifica 'hola' como 686f6c61 y round-trip")
    void hexEncodeDecode() {
        String encoded = tool.execute(Map.of("action", "hex", "op", "encode", "text", "hola"));
        assertEquals("686f6c61", encoded);
        String decoded = tool.execute(Map.of("action", "hex", "op", "decode", "text", encoded));
        assertEquals("hola", decoded);
    }

    @Test
    @DisplayName("hex: entrada inválida → error")
    void hexInvalid() {
        assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "hex", "op", "decode", "text", "xyz")));
        assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "hex", "op", "decode", "text", "abc")));
    }

    @Test
    @DisplayName("charset: windows-1252 → UTF-8 sobre texto, reporta charsets")
    void charsetText() {
        String out = tool.execute(Map.of(
            "action", "charset", "from", "windows-1252", "to", "UTF-8",
            "text", "hola áéí"));
        assertTrue(out.contains("hola áéí"), out);
        assertTrue(out.contains("windows-1252 → UTF-8"), out);
    }

    @Test
    @DisplayName("charset: sobre fichero con bytes válidos en el charset origen")
    void charsetFile() throws IOException {
        Path f = tmp.resolve("win1252.txt");
        Files.write(f, "hola áéí".getBytes(java.nio.charset.Charset.forName("windows-1252")));

        String out = tool.execute(Map.of(
            "action", "charset", "from", "windows-1252", "to", "UTF-8",
            "path", f.toString()));
        assertTrue(out.contains("hola áéí"), out);
    }

    @Test
    @DisplayName("charset: bytes inválidos en el charset origen → error")
    void charsetInvalidSequence() throws IOException {
        Path f = tmp.resolve("malo.bin");
        Files.write(f, new byte[]{(byte) 0x81, 0x00, (byte) 0xFF}); // 0x81/0xFF no definidos en windows-1252

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "charset", "from", "windows-1252", "to", "UTF-8",
                "path", f.toString())));
        assertTrue(e.getMessage().contains("windows-1252"), e.getMessage());
    }

    @Test
    @DisplayName("charset: charset no soportado → error")
    void charsetUnsupported() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "charset", "from", "UTF-8", "to", "charset-inventado-xyz", "text", "hola")));
        assertTrue(e.getMessage().contains("charset-inventado-xyz"), e.getMessage());
    }

    @Test
    @DisplayName("Salida acotada a 50 000 caracteres con aviso")
    void truncation() {
        String big = "a".repeat(60_000);
        String out = tool.execute(Map.of("action", "base64", "op", "encode", "text", big));
        assertTrue(out.contains("límite alcanzado"), "debe llevar el aviso de truncado");
        assertTrue(out.length() < 60_000, "la salida no puede superar el límite");
    }
}
