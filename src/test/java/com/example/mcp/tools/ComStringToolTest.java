package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tool `string_scan` (tarea 7.2, design D6/D9, spec com-strings).
 */
class ComStringToolTest {

    private final ComStringTool tool = new ComStringTool();

    @TempDir
    Path tempDir;

    /** Hello World de DOS: LEA DX,012Ch + INT 21h + relleno + "Hello, world$" en offset 44. */
    private static byte[] helloWorld() {
        byte[] code = new byte[57];
        code[0] = (byte) 0x8D; code[1] = 0x16; code[2] = 0x2C; code[3] = 0x01; // LEA DX,012Ch (8D /1 mod=00 reg=DX rm=6→[disp16])
        code[4] = (byte) 0xB4; code[5] = 0x09;   // MOV AH,09h
        code[6] = (byte) 0xCD; code[7] = 0x21;   // INT 21h
        code[8] = (byte) 0xC3;                   // RET
        System.arraycopy("Hello, world$".getBytes(StandardCharsets.US_ASCII), 0, code, 44, 13);
        return code;
    }

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String b64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> strings(Map<String, Object> out) {
        return (List<Map<String, Object>>) out.get("strings");
    }

    @Test
    @DisplayName("Hello, world$: off/addr/kind/length/text + referencia LEA (spec «LEA a la cadena»)")
    void helloWorldFull() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(helloWorld()))));
        assertFalse((Boolean) out.get("truncated"));
        var s = strings(out);
        assertEquals(1, s.size());
        assertEquals(44, ((Number) s.get(0).get("off")).intValue(), "D-10: off = offset 44 en el fichero");
        assertEquals("012Ch", s.get(0).get("addr"), "D-10: addr = origin + off = 012Ch");
        assertEquals("$-terminada", s.get(0).get("kind"));
        assertEquals(13, ((Number) s.get(0).get("length")).intValue());
        assertEquals("Hello, world$", s.get(0).get("text"));

        @SuppressWarnings("unchecked")
        var refs = (List<Map<String, Object>>) s.get(0).get("refs");
        assertEquals(1, refs.size());
        assertEquals(0, ((Number) refs.get(0).get("off")).intValue(), "D-10: LEA en offset 0 del fichero");
        assertEquals("0100h", refs.get(0).get("addr"));
        assertEquals("LEA", refs.get(0).get("mnemo"));
        assertEquals(List.of("DX", "[12ch]"), refs.get(0).get("operands"));
    }

    @Test
    @DisplayName("D-10: cadena en offset 0 → off:0 (offset fichero) y addr:0100h (origin+off)")
    void d10StringAtOffset0() {
        byte[] code = "hola$".getBytes(StandardCharsets.US_ASCII);
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(code))));
        var s = strings(out);
        assertEquals(1, s.size());
        assertEquals(0, ((Number) s.get(0).get("off")).intValue(), "off = offset en el fichero (0-based)");
        assertEquals("0100h", s.get(0).get("addr"), "addr = origin + off");
        assertEquals("hola$", s.get(0).get("text"));
    }

    @Test
    @DisplayName("entrada por ruta y por base64: salida idéntica (spec hash «path/texto alternativos»)")
    void pathAndB64() throws Exception {
        Path f = tempDir.resolve("hello.com");
        Files.write(f, helloWorld());
        Map<String, Object> outPath = JsonUtil.parseObject(tool.execute(args("path", f.toString())));
        Map<String, Object> outB64 = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(helloWorld()))));
        assertEquals(outPath.get("strings"), outB64.get("strings"));
        assertEquals(outPath.get("origin"), outB64.get("origin"));
    }

    @Test
    @DisplayName("max_strings excedido → primeras N + aviso de truncamiento (spec «límite de cadenas»)")
    void maxStringsExceeded() {
        byte[] code = "uno$\0dos$\0tres$".getBytes(StandardCharsets.US_ASCII);
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(code), "max_strings", 2)));
        assertTrue((Boolean) out.get("truncated"));
        assertEquals(2, strings(out).size());
        assertEquals("uno$", strings(out).get(0).get("text"));
        assertEquals("dos$", strings(out).get(1).get("text"));
        String warning = (String) out.get("warning");
        assertNotNull(warning);
        assertTrue(warning.contains("max_strings"), "warning: " + warning);
    }

    @Test
    @DisplayName("min_len:0 → IllegalArgumentException (spec «min_len inválido»)")
    void minLenZero() {
        var ex = assertThrows(IllegalArgumentException.class, () -> tool.execute(args(
                "bytes_b64", b64("abcd".getBytes(StandardCharsets.US_ASCII)), "min_len", 0)));
        assertTrue(ex.getMessage().contains("min_len"), ex.getMessage());
    }

    @Test
    @DisplayName(">64 KB → IllegalArgumentException (spec seguridad-y-limites «binario mayor de 64 KB»)")
    void over64KB() {
        byte[] big = new byte[65537];
        var ex = assertThrows(IllegalArgumentException.class, () -> tool.execute(args(
                "bytes_b64", b64(big))));
        assertNotNull(ex.getMessage());
    }
}
