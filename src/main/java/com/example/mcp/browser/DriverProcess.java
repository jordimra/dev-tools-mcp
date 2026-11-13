package com.example.mcp.browser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Ciclo de vida del proceso del driver (design D2/D7).
 *
 *  - Puerto efímero elegido por el cliente ({@code ServerSocket(0)}); el
 *    driver no imprime el puerto que elige él, así que hay que dárselo
 *    explícitamente ({@code --port=N} en chromedriver/msedgedriver,
 *    {@code --port N} en geckodriver).
 *  - Readiness por sondeo de {@code GET /status} hasta 20 s, con un
 *    reintento en otro puerto si la sondea no responde (carrera de puertos).
 *  - La salida del driver se captura en un buffer acotado (últimos 8 KB,
 *    solo memoria) para diagnosticar fallos de arranque: NUNCA se conecta
 *    al stdout del servidor (canal exclusivo del protocolo MCP).
 *  - {@link #close()} termina el driver y sus procesos hijos (navegadores)
 *    sin dejar huérfanos (spec «Errores y limpieza de sesiones»).
 */
public class DriverProcess implements DriverHandle {

    /** Sondeo de readiness por intento (design D2). */
    static final Duration READY_TIMEOUT = Duration.ofSeconds(20);

    /** Límite del buffer de salida capturada (D7): 8 KB. */
    private static final int TAIL_LIMIT = 8 * 1024;

    private final Process process;
    private final int port;
    private final StringBuilder tail = new StringBuilder();
    private volatile boolean closed = false;

    DriverProcess(Process process, int port) {
        this.process = process;
        this.port = port;
        startTailCapture();
    }

    /** Puerto local elegido para el driver (127.0.0.1). */
    public int port() { return port; }

    /** PID del proceso de driver (diagnóstico). */
    public long pid() { return process.pid(); }

    /** Últimas líneas de salida del driver (para diagnosticar fallos). */
    public synchronized String tail() { return tail.toString(); }

    /** true si ya se ha lanzado {@link #close()}. */
    public boolean isClosed() { return closed; }

    /** Elige un puerto efímero libre (se cede al cerrarlo). */
    public static int pickPort() {
        try (var s = new ServerSocket(0)) {
            return s.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo elegir un puerto efímero", e);
        }
    }

    /**
     * Arranca el driver en un puerto efímero y espera a que responda
     * {@code GET /status} (hasta 20 s por intento, con un reintento en otro
     * puerto si el primer arranque no llega a listo).
     *
     * @param driverExe ejecutable resuelto por {@link DriverResolver}
     * @param kind      tipo de driver: "chrome", "edge" o "firefox"
     * @throws W3cException si el driver no llega a listo en los dos intentos
     */
    public static DriverProcess launch(Path driverExe, String kind) {
        try {
            return launchAttempt(driverExe, kind, pickPort());
        } catch (W3cException first) {
            // Reintento con otro puerto: otro proceso pudo coger el elegido
            // (carrera de puertos, design Riesgos).
            try {
                return launchAttempt(driverExe, kind, pickPort());
            } catch (W3cException second) {
                throw new W3cException("No se pudo arrancar el driver " + driverExe
                    + ": " + second.getMessage(), (String) null, true);
            }
        }
    }

    private static DriverProcess launchAttempt(Path driverExe, String kind, int port) {
        List<String> argv = new ArrayList<>();
        argv.add(driverExe.toString());
        if (kind.equals("firefox")) {
            argv.add("--port");
            argv.add(String.valueOf(port));
        } else {
            argv.add("--port=" + port);
        }

        Process process;
        try {
            process = new ProcessBuilder(argv).start();
        } catch (IOException e) {
            throw new W3cException("No se pudo ejecutar el driver " + driverExe
                + ": " + e.getMessage(), (String) null, true);
        }

        var dp = new DriverProcess(process, port);

        var client = new W3cClient(port, Duration.ofSeconds(2));
        boolean ready = awaitReady(client, READY_TIMEOUT, process::isAlive);
        if (!ready) {
            dp.close();
            throw new W3cException("El driver " + driverExe + " no respondió en "
                + READY_TIMEOUT.getSeconds() + " s (puerto " + port + ")"
                + (dp.tail().isBlank() ? "" : " — salida: " + dp.tail()), (String) null, true);
        }
        return dp;
    }

    /**
     * Sonda {@code GET /status} hasta que el driver responde o se agota el
     * timeout (o el proceso muere, si {@code alive} devuelve false).
     *
     * @return true si el driver respondió a {@code GET /status}
     */
    static boolean awaitReady(W3cClient client, Duration timeout,
                              java.util.function.BooleanSupplier alive) {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        while (System.currentTimeMillis() < deadline) {
            if (!alive.getAsBoolean()) return false;
            try {
                com.fasterxml.jackson.databind.JsonNode st = client.status();
                // chromedriver/msedgedriver marcan value.ready:false mientras no
                // están listos; geckodriver no incluye el campo (200 = listo).
                var readyFlag = st.path("ready");
                if (readyFlag.isBoolean() && !readyFlag.asBoolean()) {
                    sleepQuietly(250);
                    continue;
                }
                return true;
            } catch (W3cException e) {
                sleepQuietly(250);
            }
        }
        return false;
    }

    /**
     * Cierra el driver y sus procesos hijos (navegadores). Idempotente y
     * best-effort: nunca lanza.
     */
    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        // Hijos (navegadores) antes de matar al driver.
        try {
            process.descendants().forEach(h -> h.destroy());
        } catch (Exception ignored) {
        }
        process.destroy();
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    /** Captura stdout/stderr del driver en el buffer acotado (D7). */
    private void startTailCapture() {
        for (var in : List.of(process.getInputStream(), process.getErrorStream())) {
            Thread t = new Thread(() -> pump(in), "browser-driver-tail");
            t.setDaemon(true);
            t.start();
        }
    }

    private void pump(InputStream in) {
        try (var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) != -1) appendTail(new String(buf, 0, n));
        } catch (IOException ignored) {
            // El proceso cerró su salida: fin de la captura.
        }
    }

    private synchronized void appendTail(String s) {
        tail.append(s);
        if (tail.length() > TAIL_LIMIT * 2) {
            tail.delete(0, tail.length() - TAIL_LIMIT);
        }
    }

    private static void sleepQuietly(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
