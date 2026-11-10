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

    // ------------------------------------------------------------------
    // D-12: referencias indirectas (tablas de punteros) + kind
    // ------------------------------------------------------------------

    /** Hex con espacios → bytes. */
    private static byte[] bytes(String hex) {
        var tokens = hex.trim().split("\\s+");
        var out = new byte[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            out[i] = (byte) Integer.parseInt(tokens[i], 16);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> firstRefs(Map<String, Object> out) {
        var s = strings(out);
        return (List<Map<String, Object>>) s.get(0).get("refs");
    }

    @Test
    @DisplayName("D-12 (a): Hello World → 1 ref directa kind:directa (inme16 en código, sin duplicado indirecto)")
    void helloWorldOneDirectRefNoDuplication() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(helloWorld()))));
        var refs = firstRefs(out);
        assertEquals(1, refs.size(), "el inme16 de la LEA está en código: no se reporta también como indirecta");
        assertEquals(0, ((Number) refs.get(0).get("off")).intValue());
        assertEquals("LEA", refs.get(0).get("mnemo"));
        assertEquals("directa", refs.get(0).get("kind"));
    }

    @Test
    @DisplayName("D-12 (b): palabra 0x0106 en data offset 2 → cadena 0106h con 1 ref indirecta off:2")
    void indirectRefEvenOffset() {
        // 00: RET  · 01: 00  · 02: 06 01 (=0x0106, data)  · 04..05: 00 00  · 06: "holl$" (addr 0106h)
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64(bytes("C3 00 06 01 00 00 68 6F 6C 6C 24")))));
        var s = strings(out);
        assertEquals(1, s.size());
        assertEquals(6, ((Number) s.get(0).get("off")).intValue());
        assertEquals("0106h", s.get(0).get("addr"), "origin 0100h + off 6 = 0106h");

        var refs = firstRefs(out);
        assertEquals(1, refs.size());
        assertEquals(2, ((Number) refs.get(0).get("off")).intValue(), "palabra de puntero en offset 2");
        assertEquals("0102h", refs.get(0).get("addr"));
        assertEquals("indirecta", refs.get(0).get("kind"));
        assertFalse(refs.get(0).containsKey("mnemo"), "indirecta: sin mnemónico");
        assertFalse(refs.get(0).containsKey("operands"), "indirecta: sin operandos");
    }

    @Test
    @DisplayName("D-12 (c): palabra 0x0106 en data offset 3 (impar) → 1 ref indirecta off:3 (regresión 0x07D7)")
    void indirectRefOddOffset() {
        // 00: RET  · 01..02: 00 00  · 03: 06 01 (=0x0106, data, offset impar)  · 05: 00  · 06: "holl$" (addr 0106h)
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64(bytes("C3 00 00 06 01 00 68 6F 6C 6C 24")))));
        var s = strings(out);
        assertEquals(6, ((Number) s.get(0).get("off")).intValue());
        assertEquals("0106h", s.get(0).get("addr"));

        var refs = firstRefs(out);
        assertEquals(1, refs.size(), "puntero en offset impar: se detecta igual que el alineado");
        assertEquals(3, ((Number) refs.get(0).get("off")).intValue());
        assertEquals("0103h", refs.get(0).get("addr"));
        assertEquals("indirecta", refs.get(0).get("kind"));
    }

    // ------------------------------------------------------------------
    // D-16: referencias indirectas a mitad de corrida (include_mid_run)
    // ------------------------------------------------------------------

    /** Ejecuta string_scan sobre los bytes, con la bandera include_mid_run a true/false. */
    private Map<String, Object> scan(byte[] code, boolean includeMidRun) {
        if (includeMidRun) {
            return JsonUtil.parseObject(tool.execute(args(
                    "bytes_b64", b64(code), "include_mid_run", Boolean.TRUE)));
        }
        return JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(code))));
    }

    @Test
    @DisplayName("D-16 (a): puntero a mitad de corrida (access_offset:3) → solo con include_mid_run:true")
    void midRunPointerDetected() {
        // 00: RET · 01: 00 · 02: 08 01 (=0x0108) · 04: 00 · 05..10: "abcdef" (addr 0105h)
        // 0x0108 ∈ [0105h, 010B) → acceso a 3 bytes del inicio de la corrida
        byte[] code = bytes("C3 00 08 01 00 61 62 63 64 65 66");

        Map<String, Object> out = scan(code, true);
        var refs = firstRefs(out);
        assertEquals(1, refs.size(), "el puntero a mitad de corrida se detecta con include_mid_run:true");
        assertEquals(2, ((Number) refs.get(0).get("off")).intValue());
        assertEquals("0102h", refs.get(0).get("addr"));
        assertEquals("indirecta", refs.get(0).get("kind"));
        assertEquals(3, ((Number) refs.get(0).get("access_offset")).intValue(), "0108h - 0105h = 3");
        assertFalse(refs.get(0).containsKey("mnemo"), "indirecta: sin mnemónico");

        // Sin la bandera (defecto false): el puntero no coincide con el inicio → sin refs
        var refsOff = firstRefs(scan(code, false));
        assertTrue(refsOff.isEmpty(), "con la bandera en false el puntero a mitad de corrida no se reporta");
    }

    @Test
    @DisplayName("D-16 (b): puntero al inicio de la corrida → access_offset:0 (compatible con el comportamiento actual)")
    void midRunAtStart() {
        // 02: 05 01 (=0x0105) apunta al inicio de "abcdef"@0105h
        byte[] code = bytes("C3 00 05 01 00 61 62 63 64 65 66");

        Map<String, Object> out = scan(code, true);
        var refs = firstRefs(out);
        assertEquals(1, refs.size());
        assertEquals(2, ((Number) refs.get(0).get("off")).intValue());
        assertEquals("indirecta", refs.get(0).get("kind"));
        assertEquals(0, ((Number) refs.get(0).get("access_offset")).intValue(), "puntero al inicio: access_offset 0");

        // Sin bandera: misma referencia pero sin el campo access_offset
        var refsOff = firstRefs(scan(code, false));
        assertEquals(1, refsOff.size());
        assertEquals(2, ((Number) refsOff.get(0).get("off")).intValue());
        assertEquals("indirecta", refsOff.get(0).get("kind"));
        assertFalse(refsOff.get(0).containsKey("access_offset"), "sin bandera: sin campo access_offset");
    }

    @Test
    @DisplayName("D-16 (c): include_mid_run:false (o ausente) → salida invariante respecto al comportamiento anterior")
    void midRunDisabledInvariant() {
        // Puntero 0x0108 a mitad de corrida: con la bandera en false no aparece ni el campo access_offset
        byte[] code = bytes("C3 00 08 01 00 61 62 63 64 65 66");

        Map<String, Object> outDefault = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(code))));
        Map<String, Object> outFalse = scan(code, false);
        assertEquals(outDefault.get("strings"), outFalse.get("strings"),
                "flag ausente y flag false producen la misma salida que el comportamiento actual");
        var refs = firstRefs(outDefault);
        assertTrue(refs.isEmpty(), "sin bandera no se reportan punteros a mitad de corrida");
        for (Map<String, Object> r : refs) {
            assertFalse(r.containsKey("access_offset"));
        }
    }

    @Test
    @DisplayName("D-16 (d): valor de palabra fuera de cualquier corrida → sin refs aunque include_mid_run:true")
    void midRunValueOutsideAnyRun() {
        // 02: 00 02 (=0x0200): no cae en ninguna corrida
        byte[] code = bytes("C3 00 00 02 00 61 62 63 64 65 66");
        Map<String, Object> out = scan(code, true);
        assertEquals(1, strings(out).size(), "la corrida abcdef sí se detecta");
        assertTrue(firstRefs(out).isEmpty(), "0x0200 no apunta a ninguna corrida");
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
