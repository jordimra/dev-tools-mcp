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
 * Tool `annotate_dos_calls` (tarea 6.2, design D5/D9, spec com-annotate).
 */
class ComAnnotateToolTest {

    private final ComAnnotateTool tool = new ComAnnotateTool();

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String b64(String hex) {
        String h = hex.replaceAll("\\s+", "");
        byte[] b = new byte[h.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        }
        return Base64.getEncoder().encodeToString(b);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calls(Map<String, Object> out) {
        return (List<Map<String, Object>>) out.get("int_calls");
    }

    @Test
    @DisplayName("INT 21h detectada con offset y vector (spec «INT 21h detectada»)")
    void int21Detected() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("CD 21 90"))));
        var c = calls(out);
        assertEquals(1, c.size());
        assertEquals(0, ((Number) c.get(0).get("off")).intValue(), "D-10: off = offset en fichero (0-based)");
        assertEquals("0100h", c.get(0).get("addr"), "D-10: addr = origin + off");
        assertEquals("21h", c.get(0).get("vector"));
    }

    @Test
    @DisplayName("MOV AH,09h + INT 21h → función 09h con significado y referencia (spec «AH inmediato conocido»)")
    void ah09hAnnotated() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("B4 09 CD 21"))));
        var c = calls(out);
        assertEquals(1, c.size());
        assertEquals(2, ((Number) c.get(0).get("off")).intValue(), "D-10: INT en offset 2 del fichero");
        assertEquals("21h", c.get(0).get("vector"));
        assertEquals("09h", c.get(0).get("function"));
        String meaning = (String) c.get(0).get("meaning");
        assertNotNull(meaning);
        assertTrue(meaning.contains("$"), "meaning: " + meaning);
        assertEquals(9, ((Number) c.get(0).get("ah")).intValue());
        assertEquals("MOV AH,09h @0100h", c.get(0).get("ah_source"));
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
    }

    @Test
    @DisplayName("INT 21h sin AH previo → determinable:false y sin significado (spec «AH no determinable»)")
    void undeterminable() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("90 CD 21"))));
        var e = calls(out).get(0);
        assertEquals(Boolean.FALSE, e.get("determinable"));
        assertEquals(null, e.get("function"));
        assertEquals(null, e.get("meaning"));
        assertEquals(null, e.get("ah_source"));
    }

    @Test
    @DisplayName("INT 10h e INT 16h anotadas con sus funciones (spec «varios vectores»)")
    void biosVectors() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64("B4 02 CD 10 B4 01 CD 16 C3"))));
        var c = calls(out);
        assertEquals(2, c.size());
        assertEquals("10h", c.get(0).get("vector"));
        assertEquals("02h", c.get(0).get("function"));
        assertTrue(((String) c.get(0).get("meaning")).contains("cursor"), "10h/02h: " + c.get(0).get("meaning"));
        assertEquals("16h", c.get(1).get("vector"));
        assertEquals("01h", c.get(1).get("function"));
        assertTrue(((String) c.get(1).get("meaning")).toLowerCase().contains("tecla"), "16h/01h: " + c.get(1).get("meaning"));
    }

    @Test
    @DisplayName("AH fuera de tabla → función con el número y «función desconocida» (spec «función no incluida»)")
    void unknownFunction() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("B4 AA CD 21"))));
        var e = calls(out).get(0);
        assertEquals(Boolean.TRUE, e.get("determinable"), "AH sí es determinable");
        assertEquals("AAh", e.get("function"));
        assertEquals("función desconocida", e.get("meaning"));
    }

    @Test
    @DisplayName("AH derivada de AX: MOV AX,4C00h + INT 21h → función 4Ch con procedencia")
    void ahFromAx() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("B8 00 4C CD 21"))));
        var e = calls(out).get(0);
        assertEquals("4Ch", e.get("function"));
        String meaning = (String) e.get("meaning");
        assertTrue(meaning.contains("retorno"), "21h/4Ch: " + meaning);
        assertEquals("MOV AX,4C00h @0100h (AH=4Ch)", e.get("ah_source"));
    }

    @Test
    @DisplayName("falta la entrada → IllegalArgumentException (isError en el servidor)")
    void missingInput() {
        assertThrows(IllegalArgumentException.class, () -> tool.execute(args()));
    }

    // ------------------------------------------------------------------
    // D-08: detección por escaneo de bytes en crudo (independiente de la alineación)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("D-08: 15 pares consecutivos CD 0B → 15 entradas 0Bh (spec «detección independiente de la alineación»)")
    void fifteenCd0b() {
        String hex = "CD 0B ".repeat(15).trim();
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64(hex))));
        var c = calls(out);
        assertEquals(15, c.size());
        c.forEach(e -> assertEquals("0Bh", e.get("vector")));
    }

    @Test
    @DisplayName("D-08: CC en flujo de código → entrada 03h (spec «INT 3»)")
    void ccInData() {
        String hex = "00 00 CC 00";
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64(hex))));
        var c = calls(out);
        assertEquals(1, c.size());
        assertEquals("03h", c.get(0).get("vector"));
        assertEquals(Boolean.FALSE, c.get(0).get("determinable"));
    }

    @Test
    @DisplayName("D-08 caso «tragado»: C7 06 12 34 CD 0B C3 → INT 0Bh detectada aunque el desensamblado la trague")
    void swallowedIntDetected() {
        // El desensamblado consume CD 0B como inmediato de MOV [disp16],inme16,
        // pero el escaneo de bytes la localiza en el offset 4
        String hex = "C7 06 12 34 CD 0B C3";
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64(hex))));
        var c = calls(out);
        assertEquals(1, c.size(), "la INT traga por el desensamblado sigue detectada");
        assertEquals("0Bh", c.get(0).get("vector"));
        assertEquals(4, ((Number) c.get(0).get("off")).intValue(), "D-10: off = offset 4 en el fichero");
        assertEquals("0104h", c.get(0).get("addr"));
        assertEquals(Boolean.FALSE, c.get(0).get("determinable"), "no alineada → AH/AX no resoluble");
    }

    @Test
    @DisplayName("D-08 estilo batería: 3×CD 0B con AH=0Bh + 1×CC → 4 entradas con AH propagada")
    void batteryLikeVectors() {
        String hex = "B4 0B CD 0B 90 B4 0B CD 0B CC B4 0B CD 0B C3";
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64(hex))));
        var c = calls(out);
        assertEquals(4, c.size(), "3×CD 0B + 1×CC");
        assertEquals("0Bh", c.get(0).get("vector"));
        assertEquals("0Bh", c.get(0).get("function"), "AH=0Bh propagado a la primera INT");
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
        assertEquals("03h", c.get(2).get("vector"));
        assertEquals("0Bh", c.get(3).get("function"));
    }

    // ------------------------------------------------------------------
    // D-11: clasificación código/data (int_calls limpia + suspected_data)
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> suspected(Map<String, Object> out) {
        return (List<Map<String, Object>>) out.get("suspected_data");
    }

    @Test
    @DisplayName("D-11 (a): RET en entrada + CD 0B en data → int_calls vacía + suspected_data")
    void intInDataGoesToSuspected() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("C3 CD 0B"))));
        assertEquals(0, calls(out).size(), "la INT en data no figura en int_calls");
        var s = suspected(out);
        assertEquals(1, s.size());
        assertEquals("0Bh", s.get(0).get("vector"));
        assertEquals(Boolean.FALSE, s.get(0).get("determinable"));
        assertEquals(null, s.get(0).get("function"));
        assertEquals(null, s.get(0).get("meaning"));
    }

    @Test
    @DisplayName("D-11 (b): INT 21h en código (AH=09h) + INT 10h tras RET → int_calls + suspected_data")
    void codeAndDataSplit() {
        // 00: MOV AH,09h · 02: INT 21h · 04: RET · 05: 00 · 06: CD 10 (data)
        Map<String, Object> out = JsonUtil.parseObject(
                tool.execute(args("bytes_b64", b64("B4 09 CD 21 C3 00 CD 10"))));
        var c = calls(out);
        assertEquals(1, c.size(), "solo la INT 21h del código figura en int_calls");
        assertEquals("21h", c.get(0).get("vector"));
        assertEquals("09h", c.get(0).get("function"), "AH=09h resuelto para la INT de código");
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
        var s = suspected(out);
        assertEquals(1, s.size(), "la CD 10 tras el RET figura en suspected_data");
        assertEquals("10h", s.get(0).get("vector"));
        assertEquals(6, ((Number) s.get(0).get("off")).intValue(), "off = offset 6 en el fichero");
        assertEquals(Boolean.FALSE, s.get(0).get("determinable"));
    }

    // ------------------------------------------------------------------
    // Vía local de promoción (doc 11 Fija 1, D-15)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Fija 1 (a): data tras RET: B4 0E CD 10 → promovida a int_calls (ah 0Eh)")
    void localPromotionWithAh() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("C3 B4 0E CD 10"))));
        var c = calls(out);
        assertEquals(1, c.size(), "la CD 10 en data se promueve por la vía local");
        assertEquals("10h", c.get(0).get("vector"));
        assertEquals("0Eh", c.get(0).get("function"));
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
        assertEquals(0, suspected(out).size(), "la INT promovida no queda en suspected_data");
    }

    @Test
    @DisplayName("Fija 1 (b): data B4 0B CD 0B → no promovida (vector no curado) → suspected_data")
    void localNotPromotedOutsideWhitelist() {
        // El 00 tras el RET impide la siembra por prólogo (Fija 3c): la región
        // posterior es data según CodeMap y la INT se evalúa solo por la vía local
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("C3 00 B4 0B CD 0B"))));
        assertEquals(0, calls(out).size(), "el 0Bh no está en la lista curada");
        var s = suspected(out);
        assertEquals(1, s.size());
        assertEquals("0Bh", s.get(0).get("vector"));
    }

    @Test
    @DisplayName("Fija 1 (c): CD 20 en data sin AH → promovida (vector sin AH), determinable:false")
    void localPromotionNoAhVector() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("C3 CD 20"))));
        var c = calls(out);
        assertEquals(1, c.size(), "el 20h no lleva función en AH → se promueve");
        assertEquals("20h", c.get(0).get("vector"));
        assertEquals(Boolean.FALSE, c.get(0).get("determinable"), "sin MOV AH previo");
        assertEquals(0, suspected(out).size());
    }

    @Test
    @DisplayName("Fija 1 (d): CC en data → suspected_data (03h no curado: breakpoint)")
    void localNotPromotedInt3() {
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64("C3 CC"))));
        assertEquals(0, calls(out).size());
        assertEquals(1, suspected(out).size());
        assertEquals("03h", suspected(out).get(0).get("vector"));
    }

    @Test
    @DisplayName("Fija 1 (e): MOV AH a >16 bytes de la INT (mismo bloque) → no promueve")
    void localWindowLimit() {
        // C3 · 00 · B4 0E · 18×NOP · CD 10: el MOV AH queda a 20 bytes de la INT
        // (el 00 tras el RET impide la siembra por prólogo de la Fija 3c)
        StringBuilder hex = new StringBuilder("C3 00 B4 0E ");
        for (int i = 0; i < 18; i++) {
            hex.append("90 ");
        }
        hex.append("CD 10");
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args("bytes_b64", b64(hex.toString()))));
        assertEquals(0, calls(out).size(), "AH fuera de la ventana ≤16 bytes → no promueve");
        assertEquals(1, suspected(out).size());
        assertEquals("10h", suspected(out).get(0).get("vector"));
    }

    // ------------------------------------------------------------------
    // Fija 3c: CodeMap multi-entrada (siembras far y por prólogo)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Fija 3c: INT de la función llamada por EA (destino far) → int_calls (CodeMap siembra far)")
    void intInFunctionCalledByEa() {
        // 00: EA 08 00 (JMP far 0108h → off 8)  03: RET
        // 04..07: data 00 00 00 00
        // 08: 55 (PUSH BP)  09: 8B EC (MOV BP,SP)  0B: B4 09 (MOV AH,09h)  0D: CD 21 (INT 21h)  0F: C3
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64("EA 08 00 C3 00 00 00 00 55 8B EC B4 09 CD 21 C3"))));
        var c = calls(out);
        assertEquals(1, c.size(), "la INT 21h de la función llamada por EA figura en int_calls");
        assertEquals("21h", c.get(0).get("vector"));
        assertEquals("09h", c.get(0).get("function"), "AH=09h resuelto en la función llamada");
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
        assertEquals(0, suspected(out).size());
    }

    @Test
    @DisplayName("Fija 3c: INT de una función situada tras un RET (prólogo PUSH) → int_calls (siembra por prólogo)")
    void intInFunctionAfterRet() {
        // 00: C3 (RET)  01: 55 (PUSH BP)  02: 8B EC  04: B4 09  06: CD 21  08: C3
        Map<String, Object> out = JsonUtil.parseObject(tool.execute(args(
                "bytes_b64", b64("C3 55 8B EC B4 09 CD 21 C3"))));
        var c = calls(out);
        assertEquals(1, c.size(), "la INT 21h de la función tras el RET figura en int_calls");
        assertEquals("21h", c.get(0).get("vector"));
        assertEquals("09h", c.get(0).get("function"));
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
        assertEquals(0, suspected(out).size());
    }
}
