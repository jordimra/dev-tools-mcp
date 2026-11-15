package com.example.mcp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Utilidad ToolArgs (change shared-tool-args-helper). Cubre wordings exactos,
 * defaults, conversión Number→int y el comportamiento con args nulos (NPE de
 * línea base). Sin red, sin ficheros.
 */
class ToolArgsTest {

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    @DisplayName("requiredStr: valor presente")
    void requiredStrPresente() {
        assertEquals("v", ToolArgs.requiredStr(args("k", "v"), "k"));
    }

    @Test
    @DisplayName("requiredStr: ausente → IAE «Falta el argumento 'k'»")
    void requiredStrAusente() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> ToolArgs.requiredStr(Map.of(), "k"));
        assertEquals("Falta el argumento 'k'", e.getMessage());
    }

    @Test
    @DisplayName("requiredParam: ausente → IAE «Falta el parámetro 'k'»")
    void requiredParamAusente() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> ToolArgs.requiredParam(Map.of(), "k"));
        assertEquals("Falta el parámetro 'k'", e.getMessage());
    }

    @Test
    @DisplayName("requiredStr: args null → NPE (comportamiento línea base)")
    void requiredStrArgsNull() {
        assertThrows(NullPointerException.class, () -> ToolArgs.requiredStr(null, "k"));
    }

    @Test
    @DisplayName("optStr: presente y ausente")
    void optStr() {
        assertEquals("v", ToolArgs.optStr(args("k", "v"), "k"));
        assertNull(ToolArgs.optStr(Map.of(), "k"));
    }

    @Test
    @DisplayName("optStrList: lista, ausente y no-lista")
    void optStrList() {
        assertEquals(List.of("a", "b"), ToolArgs.optStrList(args("k", List.of("a", "b")), "k"));
        assertNull(ToolArgs.optStrList(Map.of(), "k"));
        assertNull(ToolArgs.optStrList(args("k", "no-lista"), "k"));
    }

    @Test
    @DisplayName("intVal: Integer, Long, default por ausencia y no-Number")
    void intVal() {
        assertEquals(5, ToolArgs.intVal(args("k", 5), "k", 0));
        assertEquals(7, ToolArgs.intVal(args("k", 7L), "k", 0));
        assertEquals(42, ToolArgs.intVal(Map.of(), "k", 42));
        assertEquals(42, ToolArgs.intVal(args("k", "no-num"), "k", 42));
    }

    @Test
    @DisplayName("boolVal: TRUE, FALSE, ausente y no-Boolean")
    void boolVal() {
        assertTrue(ToolArgs.boolVal(args("k", true), "k"));
        assertFalse(ToolArgs.boolVal(args("k", false), "k"));
        assertFalse(ToolArgs.boolVal(Map.of(), "k"));
        assertFalse(ToolArgs.boolVal(args("k", "true"), "k"));
    }
}
