package com.example.mcp.browser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@link DriverProcess} (design D2/D7): sin driver real; el sondeo
 * de readiness usa el driver sintético de {@link W3cClientTest} y la limpieza
 * usa un proceso descartable.
 */
class DriverProcessTest {

    @Test
    @DisplayName("pickPort devuelve puertos efímeros válidos y distintos")
    void pickPort() {
        int a = DriverProcess.pickPort();
        int b = DriverProcess.pickPort();
        assertTrue(a > 0 && a < 65536);
        assertTrue(b > 0 && b < 65536);
        assertNotEquals(a, b);
    }

    @Test
    @DisplayName("awaitReady: el driver pasa a listo durante la ventana → true")
    void awaitReadyWhenItBecomesReady() throws Exception {
        try (var driver = new FakeWebDriver()) {
            driver.setReady(false);
            Thread t = new Thread(() -> {
                try { Thread.sleep(300); } catch (InterruptedException ignored) {
                }
                driver.setReady(true);
            });
            t.setDaemon(true);
            t.start();

            var client = new W3cClient(driver.port(), Duration.ofSeconds(2));
            assertTrue(DriverProcess.awaitReady(client, Duration.ofSeconds(5), () -> true));
        }
    }

    @Test
    @DisplayName("awaitReady: driver que nunca responde → false al agotar el timeout")
    void awaitReadyTimeout() throws Exception {
        try (var driver = new FakeWebDriver()) {
            driver.setReady(false);
            var client = new W3cClient(driver.port(), Duration.ofSeconds(1));
            long t0 = System.currentTimeMillis();
            assertFalse(DriverProcess.awaitReady(client, Duration.ofMillis(1000), () -> true));
            assertTrue(System.currentTimeMillis() - t0 >= 900, "debe agotar la ventana de timeout");
        }
    }

    @Test
    @DisplayName("awaitReady: proceso muerto → false sin esperar el timeout")
    void awaitReadyWhenProcessDies() throws Exception {
        Process dead = new ProcessBuilder("cmd", "/c", "echo", "fin").start();
        dead.waitFor(2, TimeUnit.SECONDS);
        try (var driver = new FakeWebDriver()) {
            var client = new W3cClient(driver.port(), Duration.ofSeconds(2));
            long t0 = System.currentTimeMillis();
            assertFalse(DriverProcess.awaitReady(client, Duration.ofSeconds(10),
                dead::isAlive));
            assertTrue(System.currentTimeMillis() - t0 < 2000, "debe salir antes del timeout");
        }
    }

    @Test
    @DisplayName("close(): termina un proceso largo y sus descendientes (sin huérfanos)")
    void closeKillsProcessAndChildren() throws Exception {
        // `cmd /c ping` lanza `ping` como proceso hijo (30 s de vida).
        Process p = new ProcessBuilder("cmd", "/c", "ping", "-n", "30", "127.0.0.1").start();
        var dp = new DriverProcess(p, 0);
        Thread.sleep(500); // deja arrancar al ping hijo
        assertTrue(p.isAlive(), "el proceso debe estar vivo antes del close");
        assertTrue(p.descendants().count() > 0, "debe haber descendientes (ping)");

        dp.close();
        assertTrue(p.waitFor(5, TimeUnit.SECONDS), "el proceso debe terminar tras close()");
        Thread.sleep(500); // deja morir a los descendientes
        assertEquals(0, p.descendants().count(), "no deben quedar descendientes");
        assertTrue(dp.isClosed());
    }

    @Test
    @DisplayName("tail(): captura la salida del proceso en el buffer acotado")
    void tailCapturesOutput() throws Exception {
        Process p = new ProcessBuilder("cmd", "/c", "echo", "marca-browser-12345").start();
        var dp = new DriverProcess(p, 0);
        assertTrue(p.waitFor(3, TimeUnit.SECONDS));
        Thread.sleep(300); // deja que el hilo de captura drene el buffer
        String tail = dp.tail();
        assertNotNull(tail);
        assertTrue(tail.contains("marca-browser-12345"), "la salida debe figurar en tail(): " + tail);
        dp.close();
    }

    @Test
    @DisplayName("close() es idempotente")
    void closeIdempotent() throws Exception {
        Process p = new ProcessBuilder("cmd", "/c", "echo", "x").start();
        var dp = new DriverProcess(p, 0);
        dp.close();
        assertDoesNotThrow(dp::close);
    }
}
