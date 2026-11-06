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
 * Herramienta service (spec service): list, start, stop.
 * Solo lecturas y error paths (las mutaciones reales se validan en la tarea 7.2).
 */
@EnabledOnOs(OS.WINDOWS)
class ServiceToolTest {

    private final ServiceTool tool = new ServiceTool();

    @Test
    @DisplayName("list: tabla nombre/display/estado/arranque con contadores")
    void listAll() {
        String out = tool.execute(Map.of("action", "list"));
        assertTrue(out.contains("nombre"), out);
        assertTrue(out.contains("estado"), out);
        assertTrue(out.contains("arranque"), out);
        assertTrue(out.contains("servicio(s)"), out);
        assertTrue(out.contains("en ejecución"), out);
    }

    @Test
    @DisplayName("list: filtro state:RUNNING → solo servicios en ejecución")
    void listRunning() {
        String out = tool.execute(Map.of("action", "list", "state", "RUNNING"));
        if (out.startsWith("Ningún servicio")) return; // no debería pasar en Windows
        for (String line : out.strip().split("\n")) {
            if (line.contains("servicio(s)") || line.contains("límite")) break;
            if (line.startsWith("nombre")) continue;
            assertTrue(line.contains("RUNNING"), "solo RUNNING: " + line);
        }
    }

    @Test
    @DisplayName("list: filtro state:STOPPED → solo parados (o ninguno)")
    void listStopped() {
        String out = tool.execute(Map.of("action", "list", "state", "STOPPED"));
        if (out.contains("servicio(s)")) {
            for (String line : out.strip().split("\n")) {
                if (line.contains("servicio(s)") || line.contains("límite")) break;
                if (line.startsWith("nombre")) continue;
                assertTrue(line.contains("STOPPED"), "solo STOPPED: " + line);
            }
        }
    }

    @Test
    @DisplayName("list: filtro por nombre (W32Time, siempre presente en Windows)")
    void listByName() {
        String out = tool.execute(Map.of("action", "list", "name", "W32Time"));
        assertTrue(out.contains("W32Time"), out);
        assertTrue(out.contains("1 servicio(s)"), out);
    }

    @Test
    @DisplayName("list: estado inválido → error")
    void listBadState() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "list", "state", "VOANDO")));
        assertTrue(e.getMessage().contains("RUNNING"), e.getMessage());
    }

    @Test
    @DisplayName("start: servicio inexistente → error indicando el nombre")
    void startMissing() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "start", "name", "servicio-que-no-existe-xyz")));
        assertTrue(e.getMessage().contains("servicio-que-no-existe-xyz"), e.getMessage());
    }

    @Test
    @DisplayName("stop: servicio inexistente → error indicando el nombre")
    void stopMissing() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "stop", "name", "servicio-que-no-existe-xyz")));
        assertTrue(e.getMessage().contains("servicio-que-no-existe-xyz"), e.getMessage());
    }

    @Test
    @DisplayName("start/stop: falta name → error")
    void missingName() {
        var e1 = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "start")));
        assertTrue(e1.getMessage().contains("name"), e1.getMessage());
        var e2 = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "stop")));
        assertTrue(e2.getMessage().contains("name"), e2.getMessage());
    }

    @Test
    @DisplayName("sin instalación: inputSchema no expone install/remove")
    void schemaNoInstall() {
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) tool.inputSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> action = (Map<String, Object>) props.get("action");
        @SuppressWarnings("unchecked")
        List<String> allowed = (List<String>) action.get("enum");
        assertTrue(allowed.containsAll(List.of("list", "start", "stop")), String.valueOf(allowed));
        assertTrue(!allowed.contains("install"), "no debe exponer install: " + allowed);
        assertTrue(!allowed.contains("remove"), "no debe exponer remove: " + allowed);
    }
}
