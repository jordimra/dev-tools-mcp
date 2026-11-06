package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta process (spec process): list, kill, ports.
 * El kill real se hace sobre un `ping` lanzado por el test (proceso propio,
 * seguro de matar). Solo Windows (entorno objetivo).
 */
@EnabledOnOs(OS.WINDOWS)
class ProcessToolTest {

    private final ProcessTool tool = new ProcessTool();

    @Test
    @DisplayName("list: tabla PID/nombre/memoria con procesos del sistema")
    void listAll() {
        String out = tool.execute(Map.of("action", "list"));
        assertTrue(out.contains("PID"), out);
        assertTrue(out.contains("System"), "debe listar al proceso System: " + out);
        assertTrue(out.contains("proceso(s)"), out);
    }

    @Test
    @DisplayName("list: filtro por nombre insensible a mayúsculas (JAVA → java.exe)")
    void listFilterJava() {
        String out = tool.execute(Map.of("action", "list", "name", "JAVA"));
        assertTrue(out.contains("proceso(s)"), "debe haber procesos java (el JVM de los tests): " + out);
        String body = out.substring(out.indexOf("\n") + 1);
        assertTrue(!body.isBlank(), out);
        for (String line : body.strip().split("\n")) {
            if (line.contains("proceso(s)")) break;
            if (line.contains("límite")) break;
            assertTrue(line.toLowerCase().contains("java"), "solo filas java: " + line);
        }
    }

    @Test
    @DisplayName("list: filtro sin coincidencias → mensaje claro")
    void listNoMatch() {
        String out = tool.execute(Map.of("action", "list", "name", "proceso-inexistente-xyz"));
        assertTrue(out.contains("Ningún proceso coincide"), out);
    }

    @Test
    @DisplayName("kill por PID: un ping lanzado por el test se termina")
    void killByPid() throws Exception {
        Process ping = new ProcessBuilder("ping", "-n", "30", "127.0.0.1")
            .redirectErrorStream(true).start();
        long pid = ping.pid();
        Thread.sleep(300); // deja que arranque
        assertTrue(ping.isAlive(), "ping debe estar vivo antes del kill");

        String out = tool.execute(Map.of("action", "kill", "pid", pid));
        assertTrue(out.contains("terminado"), out);
        assertTrue(out.contains(String.valueOf(pid)), out);

        Thread.sleep(500);
        assertTrue(!ping.isAlive(), "ping debe haber muerto");

        // Un segundo kill al mismo PID debe decir que no existe.
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "kill", "pid", pid)));
        assertTrue(e.getMessage().contains("no se encontró"), e.getMessage());
    }

    @Test
    @DisplayName("kill por nombre: ping.exe (todas las instancias)")
    void killByName() throws Exception {
        Process ping = new ProcessBuilder("ping", "-n", "30", "127.0.0.1")
            .redirectErrorStream(true).start();
        Thread.sleep(300);

        String out = tool.execute(Map.of("action", "kill", "name", "ping.exe"));
        assertTrue(out.contains("ping.exe"), out);
        assertTrue(out.contains("terminado"), out);

        Thread.sleep(500);
        assertTrue(!ping.isAlive(), "ping debe haber muerto");
    }

    @Test
    @DisplayName("kill: PID desconocido → error indicando que no se encontró")
    void killUnknownPid() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "kill", "pid", 99999)));
        assertTrue(e.getMessage().contains("no se encontró"), e.getMessage());
        assertTrue(e.getMessage().contains("99999"), e.getMessage());
    }

    @Test
    @DisplayName("kill: sin pid ni name → error")
    void killMissingArgs() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "kill")));
        assertTrue(e.getMessage().contains("pid"), e.getMessage());
        assertTrue(e.getMessage().contains("name"), e.getMessage());
    }

    @Test
    @DisplayName("kill: pid y name a la vez → error")
    void killBothArgs() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "kill", "pid", 1234, "name", "x.exe")));
        assertTrue(e.getMessage().contains("no ambos"), e.getMessage());
    }

    @Test
    @DisplayName("ports: tabla de puertos en escucha (o ninguno) + filtro por puerto")
    void portsListAndFilter() {
        String all = tool.execute(Map.of("action", "ports"));
        if (all.contains("en escucha")) {
            assertTrue(all.contains("PID"), all);
            // Toma el primer puerto listado y filtra por él.
            var m = Pattern.compile("\\n(\\d{1,5})\\s+TCP").matcher(all);
            assertTrue(m.find(), "debe haber un puerto numérico: " + all);
            int port = Integer.parseInt(m.group(1));
            String filtered = tool.execute(Map.of("action", "ports", "port", port));
            assertTrue(filtered.contains(String.valueOf(port)), filtered);
            assertTrue(filtered.contains("puerto(s) en escucha"), filtered);
        } else {
            assertTrue(all.contains("Sin puertos TCP en escucha"), all);
        }
    }

    @Test
    @DisplayName("ports: puerto sin escucha → libre")
    void portsFreePort() {
        String out = tool.execute(Map.of("action", "ports", "port", 1));
        assertTrue(out.contains("libre"), out);
    }

    @Test
    @DisplayName("ports: puerto inválido → error")
    void portsInvalid() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "ports", "port", 999999)));
        assertTrue(e.getMessage().contains("inválido"), e.getMessage());
    }
}
