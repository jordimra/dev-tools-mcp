package com.example.mcp;

import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Pre-filtro stdio (change migrate-to-official-mcp-sdk, design D2).
 *
 * El transporte stdio del SDK oficial cierra la sesión ante una línea que no es
 * JSON, un JSON sin forma de mensaje, una línea de más de 16 MB o un `id` nulo en
 * petición, y responde -32603 ante `params`/`arguments` no-objeto. La línea base
 * aprobada (spec protocolo-mcp: D-01, P-06, P-09, P-10, Q-02, D-03) exige
 * -32700/-32600/-32602 con la sesión viva y conservar la laxitud del parser
 * (trailing garbage, claves duplicadas).
 *
 * Este filtro es un {@link InputStream} que el SDK lee; conserva las semánticas de
 * línea base:
 *   - Parsea cada línea con {@link JsonUtil} (el parser del baseline).
 *   - Responde directamente a stdout (sincronizado, una línea completa por
 *     escritura) los errores de protocolo y descarta la línea; la sesión continúa.
 *   - Solo reenvía al SDK líneas de forma válida, reserializadas con JsonUtil
 *     (JSON limpio, sin trailing garbage).
 *   - Normaliza la llave {@code jsonrpc} (ausente/vacía/no-string → "2.0") y
 *     valida el tipo de {@code id} (string o entero en rango int): el SDK 2.x
 *     fallaría al deserializar y cerraría la sesión (D-01: sesión viva).
 *   - Retiene el EOF que entrega al SDK hasta que estén escritas las respuestas
 *     que el SDK está obligado a emitir (hold de EOF, design D4): `initialize`,
 *     las peticiones con `id` reenviadas tras `notifications/initialized` y —
 *     solo si esta notificación llegó— las reenviadas antes (el SDK las retiene
 *     hasta el exchange). Al llegar EOF el finally del bucle de lectura del SDK
 *     marca {@code isClosing} y el lambda de escritura omitiría cualquier
 *     respuesta aún pendiente.
 */
public class StdioProtocolGuard extends InputStream {

    /** Límite de longitud de línea (caracteres); coincide con el límite del transporte SDK. */
    static final int MAX_LINE_CHARS = 16 * 1024 * 1024;

    private static final byte LF = (byte) '\n';
    private static final byte CR = (byte) '\r';

    private final InputStream in;
    private final OutputStream rawOut;
    /** Envuelve stdout: cuenta las líneas que el SDK escribe como respuestas. */
    private final ResponseLineCounter out;
    private final Set<String> toolNames;

    /** Callback de drenado: se invoca una vez, en el hilo del SDK, cuando el EOF se
     *  entrega al SDK, ya con todas las respuestas de las peticiones reenviadas
     *  escritas en stdout (hold de EOF). */
    private final Runnable onDrained;

    /** Línea reenviada aún no consumida por el SDK. */
    private byte[] pending = new byte[0];
    private boolean eof = false;

    /** Respuestas que el SDK está obligado a escribir: `initialize` (siempre) y peticiones
     *  con `id` reenviadas tras `notifications/initialized`. */
    private int expectedResponses;
    /** Peticiones con `id` reenviadas antes de `initialized` (sin `initialize`): el SDK
     *  solo responde si llega la notificación (gate) → solo se esperan si finalmente se ve. */
    private int gatedRequests;
    private boolean initializedSeen;

    /** Timeout del hold de EOF en ms (package-private para tests). */
    long drainTimeoutMillis = 5000;

    public StdioProtocolGuard(InputStream in, OutputStream out, Set<String> toolNames) {
        this(in, out, toolNames, null);
    }

    /**
     * @param onDrained callback invocado una vez al drenar el EOF (ver campo);
     *                  con {@code null} (tests de unidad) el EOF se entrega de inmediato
     */
    public StdioProtocolGuard(InputStream in, OutputStream out, Set<String> toolNames, Runnable onDrained) {
        this.in = in;
        this.rawOut = out;
        this.out = new ResponseLineCounter(out);
        this.toolNames = toolNames;
        this.onDrained = onDrained;
    }

    /**
     * El {@code OutputStream} sobre el que el transporte del SDK escribe sus
     * respuestas: el mismo objeto (y por tanto el mismo monitor) que usan las
     * escrituras directas del guard, de modo que las líneas no se entrelazan.
     */
    public OutputStream output() {
        return out;
    }

    // -------------------------------------------------------------------------
    // InputStream: el transporte SDK lee las líneas reenviadas por aquí
    // -------------------------------------------------------------------------

    @Override
    public int read() throws IOException {
        int b = nextByte();
        return b;
    }

    @Override
    public int read(byte[] buf, int off, int len) throws IOException {
        if (len <= 0) {
            return 0;
        }
        if (pending.length > 0) {
            int n = Math.min(len, pending.length);
            System.arraycopy(pending, 0, buf, off, n);
            pending = n == pending.length ? new byte[0]
                    : copyOfRange(pending, n, pending.length);
            return n;
        }
        byte[] line = nextNonEmptyLine();
        if (line == null) {
            eof = true;
            return -1;
        }
        if (line.length <= len) {
            System.arraycopy(line, 0, buf, off, line.length);
            return line.length;
        }
        System.arraycopy(line, 0, buf, off, len);
        pending = copyOfRange(line, len, line.length);
        return len;
    }

    private int nextByte() throws IOException {
        if (pending.length > 0) {
            byte b = pending[0];
            pending = copyOfRange(pending, 1, pending.length);
            return b & 0xFF;
        }
        byte[] line = nextNonEmptyLine();
        if (line == null) {
            eof = true;
            return -1;
        }
        byte b = line[0];
        pending = copyOfRange(line, 1, line.length);
        return b & 0xFF;
    }

    private static byte[] copyOfRange(byte[] src, int from, int to) {
        byte[] r = new byte[to - from];
        System.arraycopy(src, from, r, 0, r.length);
        return r;
    }

    // -------------------------------------------------------------------------
    // Procesado de líneas
    // -------------------------------------------------------------------------

    /**
     * Entrega el EOF al SDK una sola vez (se detecta al leer más allá del último
     * byte). Antes, si hay peticiones reenviadas cuya respuesta aún no ha sido
     * escrita por el SDK, retiene el EOF hasta que lo estén todas (o timeout):
     * el finally del bucle de lectura del SDK marca {@code isClosing} al ver EOF
     * y el lambda de escritura omitiría cualquier respuesta pendiente.
     */
    private void deliverEof() {
        if (onDrained != null && !eof) {
            int expected = expectedResponses + (initializedSeen ? gatedRequests : 0);
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(drainTimeoutMillis);
            while (out.lineCount() < expected && System.nanoTime() < deadline) {
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (out.lineCount() < expected) {
                System.err.println("[MCP] EOF: timeout (" + drainTimeoutMillis + " ms) esperando "
                        + (expected - out.lineCount()) + " de " + expected + " respuesta(s).");
            }
        }
        if (!eof && onDrained != null) {
            eof = true;
            onDrained.run();
        }
    }

    /** Devuelve la siguiente línea que reenviar al SDK (omite las descartadas). Null en EOF. */
    private byte[] nextNonEmptyLine() throws IOException {
        if (eof) {
            return null;
        }
        byte[] line;
        do {
            line = nextLineBytes();
        } while (line != null && line.length == 0);
        if (line == null) {
            eof = true;
        }
        return line;
    }

    /** Lee una línea de {@code in}, la procesa y devuelve los bytes a reenviar (o null en EOF). */
    private byte[] nextLineBytes() throws IOException {
        var raw = new ByteArrayOutputStream();
        int c;
        boolean any = false;
        while ((c = in.read()) != -1) {
            any = true;
            if (c == LF) {
                break;
            }
            if (c != CR) {
                raw.write(c);
            }
        }
        if (!any) {
            deliverEof();
            return null; // EOF
        }
        // 'c' == -1 con any=true: último fragmento sin newline → se procesa igual.

        String line = new String(raw.toByteArray(), StandardCharsets.UTF_8);
        if (line.strip().isEmpty()) {
            // Línea vacía: el baseline la omitía; el SDK cerraría la sesión.
            return new byte[0];
        }
        if (line.length() > MAX_LINE_CHARS) {
            respondError(null, -32700, "Parse error: la línea supera el límite de 16 MB");
            return new byte[0];
        }

        Object value;
        try {
            value = JsonUtil.parse(line);
        } catch (Exception e) {
            respondError(null, -32700, "Parse error: " + e.getMessage());
            return new byte[0];
        }
        if (!(value instanceof Map<?, ?> obj)) {
            // Baseline: parseObject fallaba (CCE) y la sesión continuaba sin respuesta.
            System.err.println("[MCP] Línea descartada (no es un objeto JSON).");
            return new byte[0];
        }
        // JsonUtil solo produce LinkedHashMap<String,Object>; el cast es seguro.
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) obj;
        return processMessage(m) ? toJsonLine(m) : new byte[0];
    }

    /**
     * Valida y normaliza el mensaje (semánticas del baseline + requisitos del
     * SDK 2.x, cuya deserialización falla y mata la sesión ante:
     * {@code jsonrpc} ausente/vacío o {@code id} que no sea string|entero).
     * True si debe reenviarse al SDK.
     */
    private boolean processMessage(Map<String, Object> m) {
        Object id = m.get("id");
        String method = m.get("method") instanceof String s ? s : null;

        // Marca el fin del gateo del SDK (las peticiones pasan a estar garantizadas).
        if ("notifications/initialized".equals(method)) {
            initializedSeen = true;
        }

        // Normalización jsonrpc: el baseline no la requería; el SDK la exige
        // (Assert.hasText). Ausente, nula, vacía o no-string → "2.0".
        Object jsonrpc = m.get("jsonrpc");
        if (!(jsonrpc instanceof String s && !s.isEmpty())) {
            m.put("jsonrpc", "2.0");
        }

        if (method == null) {
            if (id != null) {
                respondError(id, -32600, "Falta 'method'");
            }
            // id==null && method==null: el baseline ignoraba en silencio.
            return false;
        }
        if (id == null) {
            if (m.containsKey("id")) {
                // "id":null: el SDK cerraría la sesión (requiere id no nulo en
                // peticiones); el baseline lo trataba como notificación sin respuesta.
                System.err.println("[MCP] Línea descartada (id nulo en petición: " + method + ").");
                return false;
            }
            return true; // notificación (sin clave id): se reenvía
        }

        // El SDK aserciona id string|entero (JSONRPCRequest); un fallo de
        // deserialización mataría la sesión → -32600 con sesión viva (D-01).
        if (!validId(id)) {
            respondError(id, -32600, "Invalid Request: 'id' debe ser string o entero");
            return false;
        }

        if (!"tools/call".equals(method)) {
            return forwarded(m);
        }

        Object params = m.get("params");
        if (params != null && !(params instanceof Map<?, ?>)) {
            respondError(id, -32602, "Invalid params: 'params' debe ser un objeto JSON");
            return false;
        }
        Map<?, ?> p = (Map<?, ?>) params;
        Object name = p == null ? null : p.get("name");
        if (name != null && !(name instanceof String)) {
            respondError(id, -32602, "Invalid params: 'name' debe ser un string");
            return false;
        }
        Object arguments = p == null ? null : p.get("arguments");
        if (arguments != null && !(arguments instanceof Map<?, ?>)) {
            respondError(id, -32602, "Invalid params: 'arguments' debe ser un objeto JSON");
            return false;
        }
        if (name == null) {
            respondError(id, -32602, "Falta 'name' en tools/call");
            return false;
        }
        String toolName = (String) name;
        if (!toolNames.contains(toolName)) {
            // Baseline: resultado JSON-RPC válido con isError:true (no error JSON-RPC).
            Map<String, Object> content = Map.of("type", "text",
                    "text", "Herramienta no encontrada: " + toolName);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("content", List.of(content));
            result.put("isError", true);
            sendLine(id, "result", result);
            return false;
        }
        return forwarded(m);
    }

    /**
     * Registra el reenvío al SDK y, si la petición espera respuesta, la cuenta
     * entre las esperadas para el hold de EOF: `initialize` siempre responde;
     * tras `notifications/initialized` todo responde; antes, solo si la
     * notificación llega al fin (el SDK retiene las peticiones hasta entonces).
     */
    private boolean forwarded(Map<String, Object> m) {
        Object id = m.get("id");
        if (id != null) {
            if ("initialize".equals(m.get("method")) || initializedSeen) {
                expectedResponses++;
            } else {
                gatedRequests++;
            }
        }
        if ("notifications/initialized".equals(m.get("method"))) {
            initializedSeen = true;
        }
        return true;
    }

    /** Id aceptable por el SDK: string, o entero que Jackson enlazará como Integer. */
    private static boolean validId(Object id) {
        if (id instanceof String) {
            return true;
        }
        return id instanceof Long l && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE;
    }

    // -------------------------------------------------------------------------
    // Respuestas directas a stdout
    // -------------------------------------------------------------------------

    private void respondError(Object id, int code, String message) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        sendLine(id, "error", error);
        System.err.println("[MCP] " + message + " (id=" + id + ")");
    }

    private void sendLine(Object id, String field, Object value) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id);
        resp.put(field, value);
        writeLine(JsonUtil.toJson(resp));
    }

    private byte[] toJsonLine(Object value) {
        return (JsonUtil.toJson(value) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Escritura atómica de línea completa, sincronizada con las escrituras del
     * SDK (mismo monitor: {@link #output()}). Suprime el conteo de respuestas
     * mientras dura la escritura: el contador debe reflejar solo líneas del SDK.
     */
    private void writeLine(String json) {
        byte[] bytes = (json + "\n").getBytes(StandardCharsets.UTF_8);
        try {
            synchronized (out) {
                out.suppressCounting = true;
                out.write(bytes);
                out.flush();
                out.suppressCounting = false;
            }
        } catch (IOException e) {
            System.err.println("[MCP] Error escribiendo respuesta directa: " + e.getMessage());
        }
    }

    /**
     * Cuenta las líneas escritas por el SDK sobre stdout (un {@code '\n'} bruto
     * por respuesta: el SDK escribe {@code json + "\n"} dentro de
     * {@code synchronized(out)} y Jackson no emite CR/LF sin escapar). Las
     * escrituras directas del guard se hacen con {@code suppressCounting}
     * activo, dentro del mismo monitor.
     * (package-private para tests.)
     */
    static final class ResponseLineCounter extends FilterOutputStream {

        volatile boolean suppressCounting;
        /** Solo lo escribe el hilo de escritura del SDK; lo lee el de lectura (volatile). */
        private volatile int lines;
        /** Referencia directa al flujo destino: evita el bucle byte a byte de
         *  {@link FilterOutputStream#write(byte[], int, int)}, que delega en
         *  {@code write(int)} y volvería a contar cada LF (doble conteo). */
        private final OutputStream target;

        ResponseLineCounter(OutputStream out) {
            super(out);
            this.target = out;
        }

        @Override
        public void write(int b) throws IOException {
            target.write(b);
            if (!suppressCounting && b == LF) {
                lines++;
            }
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            // Conteo por lote (D1): cuenta los LF del rango directamente
            // (sin delegar byte a byte en write(int)); una sola escritura.
            if (!suppressCounting) {
                for (int i = off; i < off + len; i++) {
                    if (b[i] == LF) {
                        lines++;
                    }
                }
            }
            target.write(b, off, len);
        }

        int lineCount() {
            return lines;
        }
    }
}
