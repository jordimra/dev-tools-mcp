package com.example.mcp.x86;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Carga y validación del .COM (tarea 2.1, design D9/D10).
 * Todos los fallos de entrada son {@link IllegalArgumentException}
 * (McpServer los convierte en {@code isError:true}).
 */
class ComImageTest {

    /** Construye un Map de argumentos a partir de pares clave/valor. */
    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String b64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    @Test
    @DisplayName("falta la entrada (sin path ni bytes_b64) → IllegalArgumentException")
    void missingInput() {
        assertThrows(IllegalArgumentException.class, () -> ComImage.load(args()));
        assertThrows(IllegalArgumentException.class, () -> ComImage.load(Map.of("origin", 256)));
        assertThrows(IllegalArgumentException.class, () -> ComImage.load(null));
    }

    @Test
    @DisplayName("path y bytes_b64 a la vez → IllegalArgumentException")
    void bothInputs() {
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("path", "a.com", "bytes_b64", b64(new byte[]{(byte) 0x90}))));
    }

    @Test
    @DisplayName("base64 corrupto → IllegalArgumentException")
    void corruptedB64() {
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", "!!!no es base64!!!")));
    }

    @Test
    @DisplayName(">64 KB (65 536 bytes) → IllegalArgumentException · 65 536 exactos con origin=0 → OK")
    void sizeLimit() {
        byte[] big = new byte[65537];
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b64(big))));
        byte[] max = new byte[65536];
        max[0] = (byte) 0x90; // NOP
        ComImage img = ComImage.load(args("bytes_b64", b64(max), "origin", 0));
        assertEquals(65536, img.bytes().length);
        assertEquals(0, img.origin());
    }

    @Test
    @DisplayName("origin fuera de rango (la imagen no cabe en 64 KB) → IllegalArgumentException")
    void originOutOfRange() {
        byte[] data = new byte[1000];
        // origin 65 000 + 1 000 > 65 536
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b64(data), "origin", 65000)));
        // origin > 64 KB
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b64(data), "origin", 70000)));
        // origin negativa
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b64(data), "origin", -1)));
    }

    @Test
    @DisplayName("entry fuera de la imagen → IllegalArgumentException")
    void entryOutOfRange() {
        String b = b64(new byte[16]);
        // entry < origin
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b, "origin", 256, "entry", 100)));
        // entry ≥ origin + tamaño
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b, "origin", 256, "entry", 272)));
    }

    @Test
    @DisplayName("cpu inválida → IllegalArgumentException con el valor en el mensaje")
    void invalidCpu() {
        var ex = assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("bytes_b64", b64(new byte[]{(byte) 0x90}), "cpu", "z80")));
        assertTrue(ex.getMessage().contains("z80"), "mensaje: " + ex.getMessage());
    }

    @Test
    @DisplayName("defectos: origin=256, entry=256, cpu=8086 · addressOf/entryOffset")
    void defaults() {
        byte[] data = {(byte) 0x90, (byte) 0xCD, 0x21, (byte) 0xC3};
        ComImage img = ComImage.load(args("bytes_b64", b64(data)));
        assertEquals(256, img.origin());
        assertEquals(256, img.entry());
        assertEquals(0, img.entryOffset());
        assertEquals(Cpu.CPU_8086, img.cpu());
        assertEquals(256, img.addressOf(0));
        assertEquals(260, img.addressOf(4));
    }

    @Test
    @DisplayName("origin/entry/cpu personalizados y entryOffset()")
    void custom() {
        byte[] data = new byte[64];
        ComImage img = ComImage.load(args(
            "bytes_b64", b64(data), "origin", 512, "entry", 520, "cpu", "v20"));
        assertEquals(512, img.origin());
        assertEquals(520, img.entry());
        assertEquals(8, img.entryOffset());
        assertEquals(Cpu.CPU_V20, img.cpu());
        assertEquals(520, img.addressOf(8));
    }

    @Test
    @DisplayName("origin/entry como String numérico también se aceptan")
    void numericStrings() {
        ComImage img = ComImage.load(args(
            "bytes_b64", b64(new byte[32]), "origin", "256", "entry", "258"));
        assertEquals(256, img.origin());
        assertEquals(2, img.entryOffset());
    }

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("carga por ruta (fichero real) · fichero inexistente → IllegalArgumentException")
    void byPath() throws Exception {
        Path f = tempDir.resolve("prueba.com");
        byte[] data = {(byte) 0x90, (byte) 0xCD, 0x21, (byte) 0xC3};
        Files.write(f, data);
        ComImage img = ComImage.load(args("path", f.toString(), "origin", 256));
        assertArrayEquals(data, img.bytes());
        assertEquals(256, img.entry());
        assertEquals(Cpu.CPU_8086, img.cpu());
        assertThrows(IllegalArgumentException.class,
            () -> ComImage.load(args("path", tempDir.resolve("no-existe.com").toString())));
    }

    @Test
    @DisplayName(".COM vacío (0 bytes) → IllegalArgumentException")
    void empty() {
        assertThrows(IllegalArgumentException.class,
            () -> new ComImage(new byte[0], 256, 256, Cpu.CPU_8086));
    }

    @Test
    @DisplayName("copia defensiva: alterar el array de origen no afecta a la imagen")
    void defensiveCopy() {
        byte[] data = {(byte) 0x90, (byte) 0x90};
        ComImage img = ComImage.load(args("bytes_b64", b64(data)));
        data[0] = (byte) 0x00;
        assertEquals((byte) 0x90, img.bytes()[0]);
    }
}
