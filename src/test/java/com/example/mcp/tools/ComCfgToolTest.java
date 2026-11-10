package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
 * Tool `cfg_com` (tarea 5.1, design D4/D9, spec com-cfg).
 *
 * <p>Fixture idéntico al de 3.1 (offsets relativos; origin 256):
 * <pre>
 *  00: CMP AL,01h    JNE → 8 / caída 4
 *  04: SHL AL,CL     JMP → 0 (back-edge)
 *  08: CALL 000Ch    → llamado 12, retorno 11
 *  11: RET
 *  12: MOV AL,41h · RET
 * </pre>
 */
class ComCfgToolTest {

    private final ComCfgTool tool = new ComCfgTool();

    private static final byte[] IMAGE = {
            (byte) 0x3C, 0x01,          // 00: CMP AL,01h
            (byte) 0x75, 0x04,          // 02: JNE 0008h
            (byte) 0xD2, (byte) 0xE0,   // 04: SHL AL,CL
            (byte) 0xEB, (byte) 0xF8,   // 06: JMP 0000h
            (byte) 0xE8, 0x01, 0x00,    // 08: CALL 000Ch
            (byte) 0xC3,                // 11: RET
            (byte) 0xB0, 0x41,          // 12: MOV AL,41h
            (byte) 0xC3                 // 14: RET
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
    private static Map<String, Object> block(Map<String, Object> out, int start) {
        for (Map<String, Object> b : (List<Map<String, Object>>) out.get("blocks")) {
            if (((Number) b.get("start")).intValue() == start) return b;
        }
        throw new AssertionError("no hay bloque en " + start);
    }

    /** Lista de enteros (el parser JSON devuelve Long; normalizamos a Integer para equals). */
    private static List<Integer> ints(Map<String, Object> m, String key) {
        return ((List<?>) m.get(key)).stream().map(o -> ((Number) o).intValue()).toList();
    }

    @Test
    @DisplayName("grafo del fixture sintético expuesto en JSON (bloques, preds/succs, stats)")
    void loopAndCallGraph() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(IMAGE))));
        assertEquals(256, ((Number) out.get("entry")).intValue());
        assertFalse((Boolean) out.get("truncated"));
        assertFalse(out.containsKey("warning"));

        assertEquals(5, ((List<?>) out.get("blocks")).size());

        var l = block(out, 256);
        assertEquals(260, ((Number) l.get("end")).intValue());
        assertEquals("JNE", l.get("terminator"));
        assertEquals(2, ((Number) l.get("instructions")).intValue());
        assertEquals(List.of(260), ints(l, "preds"), "back-edge: L2 → L");
        assertEquals(List.of(260, 264), ints(l, "succs"), "caída + destino del JNE");

        var l2 = block(out, 260);
        assertEquals(264, ((Number) l2.get("end")).intValue());
        assertEquals("JMP", l2.get("terminator"));
        assertEquals(List.of(256), ints(l2, "preds"));
        assertEquals(List.of(256), ints(l2, "succs"));

        var p = block(out, 264);
        assertEquals(267, ((Number) p.get("end")).intValue());
        assertEquals("CALL", p.get("terminator"));
        assertEquals(List.of(256), ints(p, "preds"));
        assertEquals(List.of(267, 268), ints(p, "succs"), "retorno + llamado");

        var ret = block(out, 267);
        assertEquals(268, ((Number) ret.get("end")).intValue());
        assertEquals("RET", ret.get("terminator"));
        assertEquals(List.of(264, 268), ints(ret, "preds"), "P (caída) + F (retorno)");
        assertTrue(ints(ret, "succs").isEmpty());

        var f = block(out, 268);
        assertEquals(271, ((Number) f.get("end")).intValue());
        assertEquals("RET", f.get("terminator"));
        assertEquals(List.of(264), ints(f, "preds"));
        assertEquals(List.of(267), ints(f, "succs"), "arista de retorno");

        var stats = (Map<String, Object>) out.get("stats");
        assertEquals(5, ((Number) stats.get("blocks")).intValue());
        assertEquals(8, ((Number) stats.get("instructions")).intValue());
        assertEquals(1, ((Number) stats.get("calls")).intValue());
        assertEquals(0, ((Number) stats.get("unresolved")).intValue());
        assertTrue(((List<?>) out.get("unresolved")).isEmpty());
    }

    @Test
    @DisplayName("JMP BX (FF E3, FF /4 registro) → entrada en unresolved con offset/mnemónico/operando")
    void unresolvedJmpBx() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(new byte[]{(byte) 0xFF, (byte) 0xE3, (byte) 0xC3}))));
        List<?> unres = (List<?>) out.get("unresolved");
        assertEquals(1, unres.size());
        var u = (Map<String, Object>) unres.get(0);
        assertEquals(256, ((Number) u.get("off")).intValue());
        assertEquals("0100h", u.get("addr"));
        assertEquals("JMP", u.get("mnemo"));
        assertEquals("BX", u.get("operand"));
        assertEquals(256, ((Number) u.get("block")).intValue());

        // El bloque termina en el JMP indirecto: sin sucesores (no hay retorno de un JMP)
        var b0 = block(out, 256);
        assertEquals("JMP", b0.get("terminator"));
        assertTrue(ints(b0, "succs").isEmpty(), "JMP indirecto no tiene arista de retorno");

        var stats = (Map<String, Object>) out.get("stats");
        assertEquals(1, ((Number) stats.get("blocks")).intValue(), "el RET tras el JMP no se alcanza");
        assertEquals(0, ((Number) stats.get("calls")).intValue());
        assertEquals(1, ((Number) stats.get("unresolved")).intValue());
    }

    @Test
    @DisplayName("max_blocks excedido → grafo parcial + aviso de truncamiento")
    void maxBlocksExceeded() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64(IMAGE), "max_blocks", 2)));
        assertTrue((Boolean) out.get("truncated"));
        assertEquals(2, ((List<?>) out.get("blocks")).size());
        String warning = (String) out.get("warning");
        assertNotNull(warning);
        assertTrue(warning.contains("max_blocks"), "warning: " + warning);
    }

    @Test
    @DisplayName("entry fuera de 64 KB → IllegalArgumentException (isError en el servidor)")
    void entryOutOfRange() {
        byte[] data = new byte[16];
        var ex = assertThrows(IllegalArgumentException.class, () -> tool.execute(args(
                "bytes_b64", b64(data), "entry", 70000)));
        assertNotNull(ex.getMessage());
        assertTrue(ex.getMessage().contains("entry"), ex.getMessage());
    }

    @Test
    @DisplayName("falta la entrada → IllegalArgumentException")
    void missingInput() {
        assertThrows(IllegalArgumentException.class, () -> tool.execute(args("max_blocks", 10)));
    }
}
