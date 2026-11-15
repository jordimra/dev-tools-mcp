package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta system_info (spec system-info). Salida básica y acotada.
 */
class SystemInfoToolTest {

    private final SystemInfoTool tool = new SystemInfoTool();

    @Test
    @DisplayName("nombre y descripción de la herramienta")
    void nombreYDescripcion() {
        assertEquals("system_info", tool.name());
        assertTrue(tool.description().toLowerCase().contains("sistema"), tool.description());
    }

    @Test
    @DisplayName("schema: objeto sin argumentos obligatorios")
    void schemaSinArgumentos() {
        Map<String, Object> schema = tool.inputSchema();
        assertEquals("object", schema.get("type"));
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) schema.get("properties");
        assertTrue(props.isEmpty(), "system_info no requiere argumentos: " + props);
    }

    @Test
    @DisplayName("execute: sin error, salida no vacía")
    void salidaBasicaSinError() {
        String out = assertDoesNotThrow(() -> tool.execute(Map.of()),
                "system_info no debe lanzar excepción (isError en el servidor)");
        assertFalse(out.isBlank(), "la salida no debe ser vacía");
    }

    @Test
    @DisplayName("execute: contiene OS, Java, procesadores y memoria")
    void contieneCamposBasicos() {
        String out = tool.execute(Map.of());
        assertTrue(out.contains("OS:"), out);
        assertTrue(out.contains("Java:"), out);
        assertTrue(out.contains("Procesadores:"), out);
        assertTrue(out.contains("Memoria:"), out);
    }

    @Test
    @DisplayName("execute: nº de procesadores coherente con Runtime")
    void procesadoresCoherentes() {
        int n = Runtime.getRuntime().availableProcessors();
        String out = tool.execute(Map.of());
        assertTrue(out.contains("Procesadores:" + n), out);
    }

    @Test
    @DisplayName("execute: salida acotada (no crece sin límite)")
    void salidaAcotada() {
        String out = tool.execute(Map.of());
        assertTrue(out.length() < 2000, "salida acotada a unas pocas líneas; longitud=" + out.length());
    }

    @Test
    @DisplayName("execute: formato estable en llamadas repetidas")
    void formatoEstable() {
        String a = tool.execute(Map.of());
        String b = tool.execute(Map.of());
        for (String etiqueta : new String[] {"OS:", "Java:", "Procesadores:", "Memoria:"}) {
            assertTrue(a.contains(etiqueta) && b.contains(etiqueta),
                    "ambas llamadas deben incluir la etiqueta «" + etiqueta + "»");
        }
    }
}