package com.example.mcp.browser;

/**
 * Error del protocolo W3C WebDriver (respuesta HTTP no-2xx con mensaje del
 * driver, o fallo a nivel de transporte).
 *
 * La bandera {@code dead} indica que la sesión ya no existe (driver o
 * navegador han muerto): la herramienta debe limpiar la sesión, no solo
 * reportar el error (spec «Errores y limpieza de sesiones»). Un timeout de
 * comando NO implica sesión muerta (página lenta); una conexión rechazada sí
 * (driver caído).
 */
public class W3cException extends RuntimeException {

    /** Código de error W3C (null si el error es de transporte). */
    private final String code;
    /** true si la sesión ha muerto y debe limpiarse. */
    private final boolean dead;

    public W3cException(String message, String code, boolean dead) {
        super(message);
        this.code = code;
        this.dead = dead;
    }

    /** Error de transporte (driver inalcanzable): la sesión se considera muerta. */
    public W3cException(String message, Throwable cause) {
        super(message, cause);
        this.code = null;
        this.dead = true;
    }

    /** Construcción con causa y estado de sesión explícito. */
    public W3cException(String message, Throwable cause, boolean dead) {
        super(message, cause);
        this.code = null;
        this.dead = dead;
    }

    /** Timeout de comando: la sesión puede seguir viva (página lenta). */
    public static W3cException timeout(String message, Throwable cause) {
        return new W3cException(message, cause, false);
    }

    public String code() { return code; }

    public boolean isDead() { return dead; }
}
