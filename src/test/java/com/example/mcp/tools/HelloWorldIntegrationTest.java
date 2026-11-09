package com.example.mcp.tools;

import com.example.mcp.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integración «Hello World de DOS» (tarea 8.1):
 * {@code B4 09 · BA 2C 01 · CD 21 · C3 · <relleno> · db "Hello, world$"}.
 *
 * <p>La cadena está en el offset 44 (dirección absoluta 012Ch), apuntada por
 * {@code MOV DX,012Ch}. Sobre el mismo binario:
 * <ul>
 *   <li>{@code annotate_dos_calls} anota {@code INT 21h} con AH=09h y su significado;</li>
 *   <li>{@code string_scan} detecta la cadena {@code $} con la referencia {@code MOV DX}.</li>
 * </ul>
 */
class HelloWorldIntegrationTest {

    private final ComAnnotateTool annotate = new ComAnnotateTool();
    private final ComStringTool strings = new ComStringTool();

    private static byte[] helloWorld() {
        byte[] code = new byte[57];
        code[0] = (byte) 0xB4; code[1] = 0x09;          // 00: MOV AH,09h
        code[2] = (byte) 0xBA; code[3] = 0x2C; code[4] = 0x01; // 02: MOV DX,012Ch
        code[5] = (byte) 0xCD; code[6] = 0x21;          // 05: INT 21h
        code[7] = (byte) 0xC3;                          // 07: RET
        // offsets 8..43: relleno 0x00
        System.arraycopy("Hello, world$".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                0, code, 44, 13);                        // 44: db "Hello, world$"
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
    private static List<Map<String, Object>> calls(Map<String, Object> out) {
        return (List<Map<String, Object>>) out.get("int_calls");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> stringList(Map<String, Object> out) {
        return (List<Map<String, Object>>) out.get("strings");
    }

    @Test
    @DisplayName("annotate_dos_calls: INT 21h AH=09h con significado y referencia de AH")
    void annotateInt21Ah09() {
        Map<String, Object> out = JsonUtil.parseObject(
                annotate.execute(args("bytes_b64", b64(helloWorld()))));
        var c = calls(out);
        assertEquals(1, c.size());
        assertEquals("21h", c.get(0).get("vector"));
        assertEquals(5, ((Number) c.get(0).get("off")).intValue(), "D-10: INT en offset 5 del fichero");
        assertEquals("0105h", c.get(0).get("addr"), "D-10: addr = origin + off");
        assertEquals("09h", c.get(0).get("function"));
        assertEquals(9, ((Number) c.get(0).get("ah")).intValue());
        String meaning = (String) c.get(0).get("meaning");
        assertNotNull(meaning);
        assertTrue(meaning.contains("$"), "21h/09h: " + meaning);
        assertEquals("MOV AH,09h @0100h", c.get(0).get("ah_source"));
        assertEquals(Boolean.TRUE, c.get(0).get("determinable"));
    }

    @Test
    @DisplayName("string_scan: cadena $ detectada con la referencia MOV DX")
    void stringWithMovRef() {
        Map<String, Object> out = JsonUtil.parseObject(
                strings.execute(args("bytes_b64", b64(helloWorld()))));
        var s = stringList(out);
        assertEquals(1, s.size());
        assertEquals("$-terminada", s.get(0).get("kind"));
        assertEquals("Hello, world$", s.get(0).get("text"));
        assertEquals(44, ((Number) s.get(0).get("off")).intValue(), "D-10: cadena en offset 44 del fichero");
        assertEquals("012Ch", s.get(0).get("addr"), "D-10: addr = origin + off");

        var refs = (List<Map<String, Object>>) s.get(0).get("refs");
        assertEquals(1, refs.size(), "MOV DX,012Ch apunta a la cadena");
        assertEquals(2, ((Number) refs.get(0).get("off")).intValue(), "D-10: MOV DX en offset 2 del fichero");
        assertEquals("MOV", refs.get(0).get("mnemo"));
    }

    @Test
    @DisplayName("consistencia entre herramientas: el offset de la cadena coincide con el destino de MOV DX")
    void crossToolConsistency() {
        Map<String, Object> annOut = JsonUtil.parseObject(
                annotate.execute(args("bytes_b64", b64(helloWorld()))));
        Map<String, Object> strOut = JsonUtil.parseObject(
                strings.execute(args("bytes_b64", b64(helloWorld()))));
        // annotate: INT 21h/09h (escribir cadena con DX) — misma operación que la cadena escaneada
        assertEquals("09h", calls(annOut).get(0).get("function"));
        assertEquals("Hello, world$", stringList(strOut).get(0).get("text"));
        assertEquals("012Ch", stringList(strOut).get(0).get("addr"));
        var refs = (List<?>) stringList(strOut).get(0).get("refs");
        assertEquals(1, refs.size(), "la cadena está referenciada por MOV DX");
    }
}
