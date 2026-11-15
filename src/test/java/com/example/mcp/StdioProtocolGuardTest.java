package com.example.mcp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pre-filtro stdio (design D2, change migrate-to-official-mcp-sdk).
 * Una prueba por comportamiento: conserva las semánticas de línea base
 * (-32700/-32600/-32602 con sesión viva, Q-02, herramienta inexistente)
 * ante líneas que el transporte SDK cerraría la sesión o contestaría -32603.
 */
class StdioProtocolGuardTest {

    private static final Set<String> TOOLS = Set.of("echo", "file");

    private ByteArrayOutputStream direct;
    private StdioProtocolGuard guard;

    @BeforeEach
    void setup() {
        direct = new ByteArrayOutputStream();
    }

    private void feed(String input) {
        guard = new StdioProtocolGuard(
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                direct, TOOLS);
    }

    /** Lee todos los bytes que el SDK recibiría a través del guard. */
    private List<String> forwarded() throws IOException {
        var buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = guard.read(tmp, 0, tmp.length)) != -1) {
            buf.write(tmp, 0, n);
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8)
                .lines().filter(l -> !l.isBlank()).toList();
    }

    private String directText() {
        return new String(direct.toByteArray(), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Línea que no es JSON → -32700 id:null y la sesión continúa")
    void lineaNoJson() throws IOException {
        feed("not json\n" + "{\"id\":2,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), "solo la línea válida debe reenviarse: " + lines);
        assertTrue(lines.get(0).contains("\"method\":\"ping\""), lines.get(0));
        assertTrue(directText().contains("\"code\":-32700"), directText());
        assertTrue(directText().contains("\"id\":null"), directText());
    }

    @Test
    @DisplayName("Líneas vacías se descartan sin respuesta")
    void lineasVacias() throws IOException {
        feed("\n   \n" + "{\"id\":1,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertEquals("", directText());
    }

    @Test
    @DisplayName("Objeto JSON sin method se descarta sin respuesta (comportamiento baseline)")
    void objetoSinMethod() throws IOException {
        feed("{\"a\":1}\n" + "{\"id\":2,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertEquals("", directText());
    }

    @Test
    @DisplayName("id presente sin method → -32600 'Falta method'")
    void idSinMethod() throws IOException {
        feed("{\"id\":7}\n" + "{\"id\":8,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(directText().contains("\"code\":-32600"), directText());
        assertTrue(directText().contains("Falta 'method'"), directText());
        assertTrue(directText().contains("\"id\":7"), directText());
    }

    @Test
    @DisplayName("tools/call con arguments no-objeto → -32602 y sesión viva (P-09, D-01)")
    void callArgumentsNoObjeto() throws IOException {
        feed("{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":[\"x\"]}}\n"
                + "{\"id\":2,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), "la línea inválida no se reenvía: " + lines);
        assertTrue(directText().contains("\"code\":-32602"), directText());
        assertTrue(directText().contains("arguments"), directText());
        assertTrue(directText().contains("\"id\":1"), directText());
    }

    @Test
    @DisplayName("tools/call con params no-objeto → -32602 y sesión viva (P-10, D-01)")
    void callParamsNoObjeto() throws IOException {
        feed("{\"id\":1,\"method\":\"tools/call\",\"params\":[1]}\n"
                + "{\"id\":2,\"method\":\"ping\"}\n");
        assertEquals(1, forwarded().size());
        assertTrue(directText().contains("\"code\":-32602"), directText());
        assertTrue(directText().contains("params"), directText());
    }

    @Test
    @DisplayName("tools/call con name no-string → -32602 (orden de validación del baseline)")
    void callNameNoString() throws IOException {
        feed("{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":5,\"arguments\":[\"x\"]}}\n");
        assertEquals(0, forwarded().size());
        assertTrue(directText().contains("\"code\":-32602"), directText());
        assertTrue(directText().contains("name"), directText());
    }

    @Test
    @DisplayName("tools/call sin name → -32602 'Falta name'")
    void callSinName() throws IOException {
        feed("{\"id\":1,\"method\":\"tools/call\",\"params\":{}}\n");
        assertEquals(0, forwarded().size());
        assertTrue(directText().contains("\"code\":-32602"), directText());
        assertTrue(directText().contains("Falta 'name'"), directText());
    }

    @Test
    @DisplayName("Herramienta inexistente → resultado isError:true (no error JSON-RPC)")
    void herramientaInexistente() throws IOException {
        feed("{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"no_existe\",\"arguments\":{}}}\n");
        assertEquals(0, forwarded().size(), "el guard responde directamente; el SDK no ve la línea");
        var resp = directText();
        assertTrue(resp.contains("\"isError\":true"), resp);
        assertTrue(resp.contains("Herramienta no encontrada: no_existe"), resp);
        assertTrue(resp.contains("\"id\":1"), resp);
        assertTrue(resp.contains("\"result\""), resp);
        assertFalse(resp.contains("\"error\""), resp);
    }

    @Test
    @DisplayName("Herramienta registrada → se reenvía al SDK")
    void herramientaRegistrada() throws IOException {
        feed("{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"message\":\"hola\"}}}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("echo"), lines.get(0));
        assertTrue(lines.get(0).contains("hola"), lines.get(0));
        assertEquals("", directText());
    }

    @Test
    @DisplayName("Trailing garbage tras el JSON se acepta y normaliza (quirk Q-02)")
    void trailingGarbage() throws IOException {
        feed("{\"id\":1,\"method\":\"ping\"} trailing garbage\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("\"method\":\"ping\""), lines.get(0));
        assertFalse(lines.get(0).contains("trailing"), lines.get(0));
    }

    @Test
    @DisplayName("id nulo explícito en petición se descarta (el SDK cerraría la sesión)")
    void idNulo() throws IOException {
        feed("{\"id\":null,\"method\":\"ping\"}\n" + "{\"id\":2,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertEquals("", directText());
    }

    @Test
    @DisplayName("Línea >16 MB → -32700 y la sesión continúa")
    void lineaSobreLimite() throws IOException {
        var sb = new StringBuilder(17 * 1024 * 1024);
        sb.append('"');
        for (int i = 0; i < 17 * 1024 * 1024; i++) sb.append('a');
        sb.append('"');
        feed(sb + "\n" + "{\"id\":1,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), "solo ping debe reenviarse");
        assertTrue(directText().contains("\"code\":-32700"), directText());
        assertTrue(directText().contains("16 MB"), directText());
    }

    @Test
    @DisplayName("Notificación (sin id) se reenvía al SDK")
    void notificacion() throws IOException {
        feed("{\"method\":\"notifications/initialized\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("notifications/initialized"), lines.get(0));
    }

    @Test
    @DisplayName("jsonrpc ausente se normaliza a 2.0 al reenviar (requisito del SDK 2.x)")
    void jsonrpcFalta() throws IOException {
        feed("{\"id\":1,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("\"jsonrpc\":\"2.0\""), lines.get(0));
        assertEquals("", directText());
    }

    @Test
    @DisplayName("id doble → -32600 y la sesión continúa (D-01)")
    void idDoble() throws IOException {
        feed("{\"id\":3.5,\"method\":\"ping\"}\n" + "{\"id\":2,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), "solo la petición válida se reenvía: " + lines);
        assertTrue(directText().contains("\"code\":-32600"), directText());
        assertTrue(directText().contains("id"), directText());
        assertTrue(directText().contains("\"id\":3.5"), directText());
    }

    @Test
    @DisplayName("id entero fuera de rango int → -32600 y la sesión continúa")
    void idFueraRangoInt() throws IOException {
        feed("{\"id\":2147483648,\"method\":\"ping\"}\n" + "{\"id\":2,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertTrue(directText().contains("\"code\":-32600"), directText());
    }

    @Test
    @DisplayName("id string o booleano: string se reenvía, booleano → -32600")
    void idStringYBooleano() throws IOException {
        feed("{\"id\":\"abc\",\"method\":\"ping\"}\n" + "{\"id\":true,\"method\":\"ping\"}\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), "solo el id string se reenvía: " + lines);
        assertTrue(lines.get(0).contains("\"id\":\"abc\""), lines.get(0));
        assertTrue(directText().contains("\"code\":-32600"), directText());
    }

    @Test
    @DisplayName("Final de línea CRLF se normaliza a LF")
    void crlf() throws IOException {
        feed("{\"id\":1,\"method\":\"ping\"}\r\n");
        var lines = forwarded();
        assertEquals(1, lines.size(), lines.toString());
        assertEquals("{\"id\":1,\"method\":\"ping\",\"jsonrpc\":\"2.0\"}", lines.get(0));
    }

    @Test
    @DisplayName("EOF retenido hasta que el SDK escribe la respuesta (hold de EOF, design D4)")
    void eofHoldUntilDrained() throws Exception {
        var outBuf = new ByteArrayOutputStream();
        var drained = new CountDownLatch(1);
        // `initialize` siempre espera respuesta → cuenta para el hold (sin
        // initialized, una petición posterior sería gateada y no se esperaría).
        var g = new StdioProtocolGuard(
                new ByteArrayInputStream(
                        "{\"id\":1,\"method\":\"initialize\",\"params\":{}}\n".getBytes(StandardCharsets.UTF_8)),
                outBuf, TOOLS, drained::countDown);
        var sdkOut = g.output();

        var reader = new Thread(() -> {
            try {
                var buf = new byte[8192];
                while (g.read(buf, 0, buf.length) != -1) {
                    // consume bytes forwarded
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        reader.start();
        Thread.sleep(200);
        assertFalse(drained.getCount() == 0, "el EOF debe estar retenido antes de escribir la respuesta");
        // El SDK escribe su respuesta por el mismo objeto (guard.output()).
        sdkOut.write("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}\n".getBytes(StandardCharsets.UTF_8));
        sdkOut.flush();
        reader.join(3000);
        assertFalse(reader.isAlive(), "el hold debe liberarse al escribir la respuesta");
        assertTrue(drained.await(3, TimeUnit.SECONDS), "el callback de drenado debe dispararse");
    }

    @Test
    @DisplayName("EOF: si la respuesta no llega, el hold acaba por timeout (design D4)")
    void eofHoldTimeout() throws Exception {
        var outBuf = new ByteArrayOutputStream();
        var drained = new CountDownLatch(1);
        var g = new StdioProtocolGuard(
                new ByteArrayInputStream(
                        "{\"id\":1,\"method\":\"initialize\",\"params\":{}}\n".getBytes(StandardCharsets.UTF_8)),
                outBuf, TOOLS, drained::countDown);
        g.drainTimeoutMillis = 300;

        var reader = new Thread(() -> {
            try {
                var buf = new byte[8192];
                while (g.read(buf, 0, buf.length) != -1) {
                    // consume bytes forwarded
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        reader.start();
        reader.join(5000);
        assertFalse(reader.isAlive(), "el hold debe terminar por timeout");
        assertTrue(drained.await(3, TimeUnit.SECONDS), "el callback de drenado debe dispararse");
    }

    @Test
    @DisplayName("Escrituras directas del guard no cuentan como respuestas del SDK")
    void directWritesNotCounted() throws Exception {
        var outBuf = new ByteArrayOutputStream();
        var drained = new CountDownLatch(1);
        var g = new StdioProtocolGuard(
                new ByteArrayInputStream(
                        ("no es json\n" + "{\"id\":1,\"method\":\"initialize\",\"params\":{}}\n")
                                .getBytes(StandardCharsets.UTF_8)),
                outBuf, TOOLS, drained::countDown);
        var sdkOut = g.output();

        var reader = new Thread(() -> {
            try {
                var buf = new byte[8192];
                while (g.read(buf, 0, buf.length) != -1) {
                    // consume bytes forwarded
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        reader.start();
        Thread.sleep(200);
        // El guard ya escribió -32700 directamente (1 línea); si contara, el
        // hold se liberaría sin respuesta del SDK.
        assertTrue(outBuf.toString(StandardCharsets.UTF_8).contains("\"code\":-32700"));
        sdkOut.write("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}\n".getBytes(StandardCharsets.UTF_8));
        sdkOut.flush();
        reader.join(3000);
        assertFalse(reader.isAlive());
        assertTrue(drained.await(3, TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("Peticiones con id antes de initialized no se esperan en el hold (gate del SDK)")
    void eofHoldIgnoresGatedRequests() throws Exception {
        var outBuf = new ByteArrayOutputStream();
        var drained = new CountDownLatch(1);
        // tools/list (id 2) llega antes de notifications/initialized: el SDK la
        // retiene sin responder → no debe bloquear el hold (timeout 5 s).
        var input = "{\"id\":1,\"method\":\"initialize\",\"params\":{}}\n"
                + "{\"id\":2,\"method\":\"tools/list\"}\n";
        var g = new StdioProtocolGuard(
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                outBuf, TOOLS, drained::countDown);
        var sdkOut = g.output();

        var reader = new Thread(() -> {
            try {
                var buf = new byte[8192];
                while (g.read(buf, 0, buf.length) != -1) {
                    // consume bytes forwarded
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        });
        long t0 = System.nanoTime();
        reader.start();
        Thread.sleep(200);
        sdkOut.write("{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}\n".getBytes(StandardCharsets.UTF_8));
        sdkOut.flush();
        reader.join(4000);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertFalse(reader.isAlive(), "el hold debe liberarse sin esperar la petición gateada");
        assertTrue(ms < 3000, "no debe esperar el timeout de 5 s: " + ms + " ms");
        assertTrue(drained.await(3, TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("write(byte[],off,len) cuenta los LF del rango [off, off+len) (D1)")
    void batchWriteCountsNewlines() throws IOException {
        feed("{}\n");
        var counter = (StdioProtocolGuard.ResponseLineCounter) guard.output();

        // Tres LF dentro del rango [1, 5); los LF fuera del rango no cuentan.
        byte[] buf = {'x', '\n', 'a', '\n', '\n', 'y', '\n'};
        counter.write(buf, 1, 4);
        assertEquals(3, counter.lineCount());

        // write(byte[]) (rango completo) suma 1.
        counter.write(new byte[]{'z', '\n'});
        assertEquals(4, counter.lineCount());
    }

    @Test
    @DisplayName("write(byte[],off,len) con suppressCounting no cuenta (D3)")
    void batchWriteSuppressedNotCounted() throws IOException {
        feed("{}\n");
        var counter = (StdioProtocolGuard.ResponseLineCounter) guard.output();

        counter.suppressCounting = true;
        counter.write(new byte[]{'a', '\n', 'b', '\n'}, 0, 4);
        counter.suppressCounting = false;
        assertEquals(0, counter.lineCount(), "las escrituras con suppressCounting no cuentan");

        counter.write(new byte[]{'c', '\n'}, 0, 2);
        assertEquals(1, counter.lineCount(), "el conteo se retoma al levantar suppressCounting");
    }

    @Test
    @DisplayName("write(int) sigue contando por LF (D2)")
    void singleByteWriteStillCounts() throws IOException {
        feed("{}\n");
        var counter = (StdioProtocolGuard.ResponseLineCounter) guard.output();

        counter.write('a');
        counter.write('\n');
        counter.write('\n');
        assertEquals(2, counter.lineCount());

        counter.suppressCounting = true;
        counter.write('\n');
        counter.suppressCounting = false;
        assertEquals(2, counter.lineCount(), "write(int) con suppressCounting no cuenta");
    }
}
