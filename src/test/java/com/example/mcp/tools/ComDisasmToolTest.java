package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
 * Tool `disasm_com` (tarea 4.1, design D9, spec com-disasm).
 * Fixture base: {@code B4 09 CD 21 C3} (MOV AH,09h · INT 21h · RET).
 */
class ComDisasmToolTest {

    private final ComDisasmTool tool = new ComDisasmTool();

    private static final byte[] FIXTURE = {
            (byte) 0xB4, 0x09,          // 00: MOV AH,09h
            (byte) 0xCD, 0x21,          // 02: INT 21h
            (byte) 0xC3                 // 04: RET
    };

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String b64(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> insns(Map<String, Object> out, int i) {
        return (Map<String, Object>) ((List<Object>) out.get("instructions")).get(i);
    }

    @SuppressWarnings("unchecked")
    private static List<String> list(Map<String, Object> out, String key) {
        return (List<String>) out.get(key);
    }

    // ------------------------------------------------------------------
    // Tarea 4.1: listado, modos, truncamiento, cpu, errores
    // ------------------------------------------------------------------

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("listado por ruta y por base64: resultado idéntico (spec «desensamblado por base64»)")
    void pathAndB64Identical() throws Exception {
        Path f = tempDir.resolve("prueba.com");
        Files.write(f, FIXTURE);
        Map<String, Object> outPath = JsonUtil.parseObject(tool.execute(args("path", f.toString())));
        Map<String, Object> outB64 = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(FIXTURE))));
        assertEquals(outPath.get("instructions"), outB64.get("instructions"));
        assertEquals(outPath.get("text"), outB64.get("text"));
        assertEquals(outPath.get("origin"), outB64.get("origin"));
    }

    @Test
    @DisplayName("B4 09 / CD 21 en el listado: MOV AH,09h + INT 21h (recursivo, RET no alcanzable)")
    void movAh09hAndInt21h() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(FIXTURE))));
        assertEquals("recursive", out.get("mode"));
        assertEquals(256, ((Number) out.get("origin")).intValue());
        assertEquals(256, ((Number) out.get("entry")).intValue());
        assertEquals("8086", out.get("cpu"));
        assertFalse((Boolean) out.get("truncated"));

        Map<String, Object> i0 = insns(out, 0);
        assertEquals(0, ((Number) i0.get("off")).intValue(), "D-10: off = offset en fichero (0-based)");
        assertEquals("0100h", i0.get("addr"), "D-10: addr = origin + off");
        assertEquals("B4 09", i0.get("bytes"));
        assertEquals("MOV", i0.get("mnemo"));
        assertEquals(List.of("AH", "09h"), list(i0, "operands"));

        Map<String, Object> i1 = insns(out, 1);
        assertEquals("0102h", i1.get("addr"));
        assertEquals("CD 21", i1.get("bytes"));
        assertEquals("INT", i1.get("mnemo"));
        assertEquals(List.of("21h"), list(i1, "operands"));

        String text = (String) out.get("text");
        assertTrue(text.contains("MOV AH,09h"), "texto: " + text);
        assertTrue(text.contains("INT 21h"), "texto: " + text);
        assertTrue(text.contains("0100: B4 09"), "texto: " + text);
    }

    @Test
    @DisplayName("modo lineal: desensambra también tras el INT (3 instrucciones, incl. RET)")
    void linearMode() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(FIXTURE), "mode", "linear")));
        assertEquals("linear", out.get("mode"));
        assertEquals(3, ((List<?>) out.get("instructions")).size());
        assertEquals("RET", insns(out, 2).get("mnemo"));
    }

    @Test
    @DisplayName("modo lineal con start: comienza en la dirección indicada")
    void linearCustomStart() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(FIXTURE), "mode", "linear", "start", 258)));
        assertEquals(2, ((List<?>) out.get("instructions")).size());
        assertEquals("0102h", insns(out, 0).get("addr"));
        assertEquals("INT", insns(out, 0).get("mnemo"));
    }

    @Test
    @DisplayName("truncamiento por max_instructions: 5 de 20 + aviso")
    void truncationByMaxInstructions() {
        byte[] nops = new byte[20];
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(nops), "mode", "linear", "max_instructions", 5)));
        assertTrue((Boolean) out.get("truncated"));
        assertEquals(5, ((List<?>) out.get("instructions")).size());
        String warning = (String) out.get("warning");
        assertNotNull(warning);
        assertTrue(warning.contains("max_instructions"), "warning: " + warning);
    }

    @Test
    @DisplayName("cpu inválida → IllegalArgumentException listando los valores admitidos")
    void invalidCpu() {
        var ex = assertThrows(IllegalArgumentException.class, () -> tool.execute(args(
                "bytes_b64", b64(FIXTURE), "cpu", "z80")));
        assertTrue(ex.getMessage().contains("z80"), ex.getMessage());
        assertTrue(ex.getMessage().contains("8086"), ex.getMessage());
        assertTrue(ex.getMessage().contains("80186"), ex.getMessage());
        assertTrue(ex.getMessage().contains("v20"), ex.getMessage());
    }

    @Test
    @DisplayName("opcode no reconocido (62h) → línea DB, sin excepción")
    void unknownOpcodeIsDb() {
        byte[] code = {(byte) 0x62, (byte) 0xC3};
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(code), "mode", "linear")));
        Map<String, Object> i0 = insns(out, 0);
        assertEquals("DB", i0.get("mnemo"));
        assertEquals(List.of("62h"), list(i0, "operands"));
        assertEquals("RET", insns(out, 1).get("mnemo"));
    }

    @Test
    @DisplayName("byte 06: PUSH ES en 8086/80186/v20 (D-14: 8086 válido; antes era DB en 8086)")
    void pushEsAllCpus() {
        byte[] code = {(byte) 0x06, (byte) 0xC3};
        for (String cpu : new String[]{"8086", "80186", "v20"}) {
            Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                    "bytes_b64", b64(code), "cpu", cpu, "mode", "linear")));
            assertEquals("PUSH ES", insns(out, 0).get("mnemo"), "cpu " + cpu);
            assertEquals(cpu, out.get("cpu"));
        }
    }

    @Test
    @DisplayName("mode inválido → IllegalArgumentException con los modos admitidos")
    void invalidMode() {
        var ex = assertThrows(IllegalArgumentException.class, () -> tool.execute(args(
                "bytes_b64", b64(FIXTURE), "mode", "turbo")));
        assertTrue(ex.getMessage().contains("turbo"), ex.getMessage());
        assertTrue(ex.getMessage().contains("linear"), ex.getMessage());
        assertTrue(ex.getMessage().contains("recursive"), ex.getMessage());
    }

    @Test
    @DisplayName("start fuera de la imagen → IllegalArgumentException con la dirección")
    void startOutOfRange() {
        var ex = assertThrows(IllegalArgumentException.class, () -> tool.execute(args(
                "bytes_b64", b64(FIXTURE), "mode", "linear", "start", 999)));
        assertTrue(ex.getMessage().contains("999"), ex.getMessage());
    }

    // ------------------------------------------------------------------
    // Tarea 4.2: modo recursive
    // ------------------------------------------------------------------

    @Test
    @DisplayName("recursivo con JMP directo: continúa en el destino; los bytes tras el terminador no se desensamblan")
    void recursiveFollowsDirectJmp() {
        byte[] code = {
                (byte) 0xEB, 0x04,                          // 00: JMP 0006h (terminador)
                (byte) 0x90, (byte) 0x90, (byte) 0x90, (byte) 0x90, // 02..05: NOP inalcanzables
                (byte) 0xB0, 0x41,                          // 06: MOV AL,41h
                (byte) 0xC3                                 // 08: RET
        };
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(code))));
        var mneos = ((List<Object>) out.get("instructions")).stream()
                .map(m -> (String) ((Map<?, ?>) m).get("mnemo")).toList();
        assertEquals(List.of("JMP", "MOV", "RET"), mneos, "los NOP tras el JMP no se listan");
        assertEquals("0106h", insns(out, 1).get("addr"), "el destino del salto se lista en su dirección");
        assertEquals(List.of("AL", "41h"), list(insns(out, 1), "operands"));

        // El modo lineal, en cambio, desensambra las 7 instrucciones de los 8 bytes
        Map<String, Object> lin = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(code), "mode", "linear")));
        assertEquals(7, ((List<?>) lin.get("instructions")).size());
    }

    @Test
    @DisplayName("recursivo: bloque termina en RET (no se desensambulan bytes tras él, spec «con retornado»)")
    void recursiveStopsAtRet() {
        byte[] code = {(byte) 0xB0, 0x41, (byte) 0xC3, (byte) 0x90}; // MOV AL,41h · RET · NOP
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(code))));
        assertEquals(2, ((List<?>) out.get("instructions")).size(), "el NOP tras el RET no se lista");
        assertEquals("RET", insns(out, 1).get("mnemo"));
    }

    @Test
    @DisplayName("texto > 100 000 caracteres → acotado a 100 000 + aviso (spec «truncamiento de texto»)")
    void textCappedAt100k() {
        byte[] nops = new byte[65536];
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(nops), "origin", 0, "mode", "linear", "max_instructions", 10000)));
        assertTrue((Boolean) out.get("truncated"));
        String text = (String) out.get("text");
        assertEquals(100_000, text.length());
        String warning = (String) out.get("warning");
        assertNotNull(warning);
        assertTrue(warning.contains("100000") || warning.contains("caracteres"), "warning: " + warning);
    }

    @Test
    @DisplayName("D-10: entrada de 2 B (CD 21) → off:0 (offset fichero) y addr:0100h (origin+off)")
    void d10OffAddrSemantics() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(new byte[]{(byte) 0xCD, 0x21}), "mode", "linear")));
        Map<String, Object> i0 = insns(out, 0);
        assertEquals(0, ((Number) i0.get("off")).intValue(), "off = offset en el fichero (0-based)");
        assertEquals("0100h", i0.get("addr"), "addr = origin + off");
        assertEquals("INT", i0.get("mnemo"));
        assertEquals(List.of("21h"), list(i0, "operands"));
    }

    // ------------------------------------------------------------------
    // D-07: rebasado de destinos relativos a origin (spec «Formato del listado»)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D-07: 75 06 en 0100h → JNE 0108h · E8 02 00 → CALL 0105h · EB 03 en 0124h → JMP 0129h")
    void relativeTargetsRebasedToOrigin() {
        // 75 06 (JNE rel8=+6) en offset 0, origin 256 (0100h): destino 0100h + (2+6) = 0108h
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(new byte[]{(byte) 0x75, 0x06, (byte) 0xC3}), "mode", "linear")));
        Map<String, Object> i0 = insns(out, 0);
        assertEquals("JNE", i0.get("mnemo"));
        assertEquals(List.of("0108h"), list(i0, "operands"), "destino en el marco de origin");
        assertEquals("0100h", i0.get("addr"), "coherencia con la columna addr");
        String text = (String) out.get("text");
        assertTrue(text.contains("JNE 0108h"), "texto: " + text);

        // E8 02 00 (CALL rel16=+2) en offset 0: destino 0100h + (3+2) = 0105h
        Map<String, Object> outCall = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(new byte[]{(byte) 0xE8, 0x02, 0x00, (byte) 0xC3}), "mode", "linear")));
        Map<String, Object> c0 = insns(outCall, 0);
        assertEquals("CALL", c0.get("mnemo"));
        assertEquals(List.of("0105h"), list(c0, "operands"));

        // EB 03 (JMP rel8=+3) en la dirección 0124h (offset 0x24): destino 0124h + 2 + 3 = 0129h
        byte[] buf = new byte[0x24 + 3];
        java.util.Arrays.fill(buf, (byte) 0x90);              // relleno NOP
        buf[0x24] = (byte) 0xEB; buf[0x25] = 0x03; buf[0x26] = (byte) 0xC3;
        Map<String, Object> outJmp = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(buf), "mode", "linear")));
        @SuppressWarnings("unchecked")
        Map<String, Object> jmp = ((List<Map<String, Object>>) outJmp.get("instructions")).stream()
                .filter(m -> "0124h".equals(m.get("addr")))
                .findFirst().orElseThrow();
        assertEquals("JMP", jmp.get("mnemo"));
        assertEquals(List.of("0129h"), list(jmp, "operands"));
    }

    // ------------------------------------------------------------------
    // Fija 4 (D-18): tabla FF /n del silicio 8086 — 6 vectores del juego (design D-C)
    // ------------------------------------------------------------------

    /** Fixture sintético: 0x4000 B a cero con las 6 secuencias Fija 4 en sus offsets exactos. */
    private static byte[] fija4Bytes() {
        byte[] buf = new byte[0x4000];
        putSeq(buf, 0x34CD, new byte[]{(byte) 0xC7, 0x46, 0x02, 0x00, 0x00});           // MOV [BP+2h],0000h
        putSeq(buf, 0x34E2, new byte[]{(byte) 0x8B, (byte) 0x84, (byte) 0x29, 0x08});   // MOV AX,[SI+829h]
        putSeq(buf, 0x34EA, new byte[]{(byte) 0xFF, 0x76, 0x02});                       // FF /6 PUSH [BP+2h]
        putSeq(buf, 0x3538, new byte[]{(byte) 0x2E, (byte) 0xFF, (byte) 0xA4, 0x27, 0x36}); // CS:JMP [SI+3627h]
        putSeq(buf, 0x359E, new byte[]{(byte) 0xFF, 0x46, 0x10});                       // FF /0 INC [BP+10h]
        putSeq(buf, 0x35E8, new byte[]{(byte) 0xFF, 0x36, 0x4F, 0x08});                 // FF /6 PUSH [84fh]
        return buf;
    }

    private static void putSeq(byte[] buf, int off, byte[] seq) {
        System.arraycopy(seq, 0, buf, off, seq.length);
    }

    /** Primera instrucción de `disasm_com` (cpu:8086, origin:0, mode:linear, start=<off>) sobre el fixture Fija 4. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> f4First(int start) {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(fija4Bytes()), "cpu", "8086", "origin", 0,
                "mode", "linear", "start", start)));
        return (Map<String, Object>) ((List<Object>) out.get("instructions")).get(0);
    }

    @Test
    @DisplayName("Fija 4 · 0x34CD: C7 46 02 00 00 → MOV [BP+2h],0000h (ya correcto; se fija)")
    void f4MovBp2h() {
        Map<String, Object> i = f4First(0x34CD);
        assertEquals("MOV", i.get("mnemo"));
        assertEquals(List.of("[BP+2h]", "0000h"), list(i, "operands"));
        assertEquals(List.of(), i.get("prefixes"));
    }

    @Test
    @DisplayName("Fija 4 · 0x34E2: 8B 84 29 08 → MOV AX,[SI+829h] (se fija)")
    void f4MovAxSi829h() {
        Map<String, Object> i = f4First(0x34E2);
        assertEquals("MOV", i.get("mnemo"));
        assertEquals(List.of("AX", "[SI+829h]"), list(i, "operands"));
        assertEquals(List.of(), i.get("prefixes"));
    }

    @Test
    @DisplayName("Fija 4 · 0x34EA: FF 76 02 → PUSH [BP+2h] (FF /6; antes DEC)")
    void f4PushBp2h() {
        Map<String, Object> i = f4First(0x34EA);
        assertEquals("PUSH", i.get("mnemo"));
        assertEquals(List.of("[BP+2h]"), list(i, "operands"));
        assertEquals(List.of(), i.get("prefixes"));
    }

    @Test
    @DisplayName("Fija 4 · 0x3538: 2E FF A4 27 36 → JMP [SI+3627h] con CS (FF /4; antes DEC; no CALL)")
    void f4CsJmpSi3627h() {
        Map<String, Object> i = f4First(0x3538);
        assertEquals("JMP", i.get("mnemo"));
        assertEquals(List.of("[SI+3627h]"), list(i, "operands"));
        assertEquals(List.of("CS"), i.get("prefixes"));
    }

    @Test
    @DisplayName("Fija 4 · 0x359E: FF 46 10 → INC [BP+10h] (FF /0; antes PUSH)")
    void f4IncBp10h() {
        Map<String, Object> i = f4First(0x359E);
        assertEquals("INC", i.get("mnemo"));
        assertEquals(List.of("[BP+10h]"), list(i, "operands"));
        assertEquals(List.of(), i.get("prefixes"));
    }

    @Test
    @DisplayName("Fija 4 · 0x35E8: FF 36 4F 08 → PUSH [84fh] (FF /6 sobre [disp16]; antes DEC)")
    void f4Push84fh() {
        Map<String, Object> i = f4First(0x35E8);
        assertEquals("PUSH", i.get("mnemo"));
        assertEquals(List.of("[84fh]"), list(i, "operands"));
        assertEquals(List.of(), i.get("prefixes"));
    }
}
