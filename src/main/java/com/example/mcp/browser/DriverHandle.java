package com.example.mcp.browser;

/**
 * Handle de un driver arrancado: puerto local en 127.0.0.1 y cierre de sus
 * procesos. Lo implementa {@link DriverProcess} (producción) y el driver
 * sintético de los tests (design D8).
 */
public interface DriverHandle extends AutoCloseable {

    /** Puerto local del driver. */
    int port();

    /** Cierra el driver y sus procesos (idempotente, nunca lanza). */
    @Override
    void close();
}
