package com.example.mcp.browser;

import java.time.Duration;

/**
 * Estado de una sesión de navegador activa (una por navegador, DEC-B2).
 *
 * Agrupa el proceso del driver, el cliente W3C, el id de sesión W3C y los
 * parámetros de arranque (modo y timeout). El cierre es best-effort
 * (nunca lanza): {@code DELETE /session} al driver (que mata al navegador)
 * y {@link DriverHandle#close()} como red de seguridad (design D5).
 */
public final class BrowserSession {

    private final String browser;
    private final DriverHandle driver;
    private final W3cClient client;
    private final String sessionId;
    private final boolean headless;
    private final int timeoutSeconds;

    public BrowserSession(String browser, DriverHandle driver, W3cClient client,
                          String sessionId, boolean headless, int timeoutSeconds) {
        this.browser = browser;
        this.driver = driver;
        this.client = client;
        this.sessionId = sessionId;
        this.headless = headless;
        this.timeoutSeconds = timeoutSeconds;
    }

    /** Navegador: "chrome", "edge" o "firefox". */
    public String browser() { return browser; }

    public W3cClient client() { return client; }

    /** Id de sesión W3C. */
    public String id() { return sessionId; }

    public boolean headless() { return headless; }

    /** Timeout de carga (segundos) acordado en {@code start}. */
    public int timeoutSeconds() { return timeoutSeconds; }

    /** Timeout de comando HTTP: {@code timeout_seconds + 30 s} (design D2). */
    public Duration commandTimeout() {
        return Duration.ofSeconds(timeoutSeconds + 30L);
    }

    /** Cierra sesión y procesos de forma best-effort (nunca lanza). */
    public void closeQuietly() {
        try {
            client.deleteSession(sessionId);
        } catch (W3cException ignored) {
            // La sesión ya no existía; sigue la limpieza de procesos.
        }
        driver.close();
    }
}
