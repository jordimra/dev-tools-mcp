package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta registry (spec registry): solo lectura (list, get).
 * Claves estables de Windows para no depender del estado de la máquina.
 */
@EnabledOnOs(OS.WINDOWS)
class RegistryToolTest {

    private final RegistryTool tool = new RegistryTool();

    private static final String KEY = "HKLM\\SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion";

    @Test
    @DisplayName("list: subclaves y valores (nombre, tipo, datos) de una clave estable")
    void listKnownKey() {
        String out = tool.execute(Map.of("action", "list", "path", KEY));
        assertTrue(out.contains("Clave: " + KEY), out);
        assertTrue(out.contains("SystemRoot"), "valor SystemRoot: " + out);
        assertTrue(out.contains("REG_SZ"), out);
        assertTrue(out.contains("subclave(s)"), out);
        assertTrue(out.contains("valor(es)"), out);
    }

    @Test
    @DisplayName("list: clave inexistente → error incluyendo la ruta")
    void listMissingKey() {
        String bad = "HKLM\\SOFTWARE\\CLAVE-QUE-NO-EXISTE-XYZ";
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "list", "path", bad)));
        assertTrue(e.getMessage().contains("No existe"), e.getMessage());
        assertTrue(e.getMessage().contains(bad), e.getMessage());
    }

    @Test
    @DisplayName("get: tipo y datos de un valor existente")
    void getExistingValue() {
        String out = tool.execute(Map.of(
            "action", "get", "path", KEY, "name", "CurrentVersion"));
        assertTrue(out.contains("Valor: CurrentVersion"), out);
        assertTrue(out.contains("Tipo: REG_SZ"), out);
        assertTrue(out.contains("Datos: "), out);
    }

    @Test
    @DisplayName("get: valor inexistente → error con la ruta consultada")
    void getMissingValue() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "get", "path", KEY, "name", "ValorQueNoExisteXyz")));
        assertTrue(e.getMessage().contains("ValorQueNoExisteXyz"), e.getMessage());
        assertTrue(e.getMessage().contains(KEY), e.getMessage());
    }

    @Test
    @DisplayName("get: falta el argumento name → error")
    void getMissingName() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "get", "path", KEY)));
        assertTrue(e.getMessage().contains("name"), e.getMessage());
    }

    @Test
    @DisplayName("solo lectura: inputSchema no expone set/write/delete")
    void schemaReadOnly() {
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) tool.inputSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> action = (Map<String, Object>) props.get("action");
        @SuppressWarnings("unchecked")
        List<String> allowed = (List<String>) action.get("enum");
        assertTrue(allowed.containsAll(List.of("list", "get")), String.valueOf(allowed));
        assertTrue(!allowed.contains("set"), "no debe exponer set: " + allowed);
        assertTrue(!allowed.contains("write"), "no debe exponer write: " + allowed);
        assertTrue(!allowed.contains("delete"), "no debe exponer delete: " + allowed);
    }

    @Test
    @DisplayName("acción de escritura → error indicando solo lectura")
    void writeRejected() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "set", "path", KEY, "name", "x", "value", "1")));
        assertTrue(e.getMessage().contains("solo lectura") || e.getMessage().contains("set"),
            e.getMessage());
    }
}
