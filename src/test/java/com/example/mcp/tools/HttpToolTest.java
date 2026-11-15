package com.example.mcp.tools;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests de {@link HttpTool} (change add-http-tool, design D8): servidor HTTP
 * sintético en loopback (127.0.0.1, puerto dinámico); sin red real.
 */
class HttpToolTest {

    private HttpServer server;
    private HttpTool tool;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // /eco: eco de método, Content-Type y cuerpo.
        server.createContext("/eco", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String out = "method=" + exchange.getRequestMethod()
                    + "; content-type=" + exchange.getRequestHeaders().getFirst("Content-Type")
                    + "; body=[" + body + "]";
            byte[] bytes = out.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("X-Eco", "si");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        // /grande: 100 000 bytes (para probar el truncamiento a 64 KB).
        server.createContext("/grande", exchange -> {
            byte[] bytes = new byte[100_000];
            java.util.Arrays.fill(bytes, (byte) 'a');
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        // /lento: responde a los 5 s (para probar el timeout de la petición).
        server.createContext("/lento", exchange -> {
            try {
                Thread.sleep(5_000);
                exchange.sendResponseHeaders(200, -1);
            } catch (Exception ignored) {
                // El cliente ya interrumpió la petición por timeout.
            } finally {
                exchange.close();
            }
        });
        // /binario: 10 240 bytes con patrón predecible (para download).
        server.createContext("/binario", exchange -> {
            byte[] bytes = new byte[10_240];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) (i % 251);
            }
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        // /grandisimo: 200 000 bytes (para download sobre el límite probatorio).
        server.createContext("/grandisimo", exchange -> {
            byte[] bytes = new byte[200_000];
            java.util.Arrays.fill(bytes, (byte) 'b');
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        // /inexistente: 404 (para download sobre recurso inexistente).
        server.createContext("/inexistente", exchange -> {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        tool = new HttpTool();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    @Test
    @DisplayName("GET 200: código, encabezados y cuerpo (formato D4)")
    void getExitoso() {
        var out = tool.execute(Map.of(
                "action", "request", "method", "GET", "url", url("/eco")));
        assertTrue(out.startsWith("HTTP 200 OK"), out);
        // El JDK normaliza a minúsculas los nombres de encabezado de respuesta.
        assertTrue(out.toLowerCase().contains("x-eco: si"), out);
        assertTrue(out.contains("body=[]"), out);
    }

    @Test
    @DisplayName("POST con cuerpo y headers: el servidor sintético los eco")
    void postConCuerpoYHeaders() {
        var out = tool.execute(Map.of(
                "action", "request", "method", "POST", "url", url("/eco"),
                "body", "hola mundo",
                "headers", Map.of("Content-Type", "text/plain", "X-Mi", "42")));
        assertTrue(out.contains("method=POST"), out);
        assertTrue(out.contains("content-type=text/plain"), out);
        assertTrue(out.contains("body=[hola mundo]"), out);
    }

    @Test
    @DisplayName("GET y POST sin body: la petición se envía sin cuerpo")
    void sinCuerpoPorDefecto() {
        var get = tool.execute(Map.of("action", "request", "method", "GET", "url", url("/eco")));
        assertTrue(get.contains("body=[]"), get);
        var post = tool.execute(Map.of("action", "request", "method", "POST", "url", url("/eco")));
        assertTrue(post.contains("body=[]"), post);
    }

    @Test
    @DisplayName("HEAD: respuesta con código y encabezados, sin cuerpo")
    void headSinCuerpo() {
        var out = tool.execute(Map.of(
                "action", "request", "method", "HEAD", "url", url("/eco")));
        assertTrue(out.startsWith("HTTP 200"), out);
        assertTrue(out.toLowerCase().contains("x-eco: si"), out);
        assertTrue(!out.contains("method="), "HEAD no debe emitir cuerpo: " + out);
    }

    @Test
    @DisplayName("URL ftp:// → error indicando solo http/https")
    void esquemaNoSoportado() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
                "action", "request", "method", "GET", "url", "ftp://host/fichero")));
        assertTrue(e.getMessage().contains("http/https"), e.getMessage());
    }

    @Test
    @DisplayName("timeout_seconds: defecto 30, tope 120 (sin red)")
    void clampingDeTimeout() {
        assertEquals(30, HttpTool.resolveTimeoutSeconds(null));
        assertEquals(15, HttpTool.resolveTimeoutSeconds(15));
        assertEquals(120, HttpTool.resolveTimeoutSeconds(300));
    }

    @Test
    @DisplayName("cuerpo de 100 KB → truncado a 64 KB con aviso")
    void cuerpoTruncado() {
        var out = tool.execute(Map.of(
                "action", "request", "method", "GET", "url", url("/grande")));
        assertTrue(out.contains("[AVISO: cuerpo truncado a 64 KB (65 536 bytes)]"),
                "falta el aviso de truncado (longitud=" + out.length() + ")");
        assertTrue(out.length() < 70_000, "el cuerpo no está acotado: " + out.length());
    }

    @Test
    @DisplayName("timeout_seconds:1 contra handler lento → error de timeout")
    void timeoutDePeticion() {
        var e = assertThrows(RuntimeException.class, () -> tool.execute(Map.of(
                "action", "request", "method", "GET", "url", url("/lento"),
                "timeout_seconds", 1)));
        assertTrue(e.getMessage().contains("Timeout"), e.getMessage());
    }

    @Test
    @DisplayName("host no resoluble → error de DNS")
    void falloDns() {
        var e = assertThrows(RuntimeException.class, () -> tool.execute(Map.of(
                "action", "request", "method", "GET", "url",
                "http://no-existe.invalid/x")));
        assertTrue(e.getMessage().contains("DNS"), e.getMessage());
    }

    @Test
    @DisplayName("puerto cerrado → error de conexión")
    void falloConexion() throws Exception {
        int puerto;
        try (var ss = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))) {
            puerto = ss.getLocalPort();
        }
        var e = assertThrows(RuntimeException.class, () -> tool.execute(Map.of(
                "action", "request", "method", "GET",
                "url", "http://127.0.0.1:" + puerto + "/x")));
        assertTrue(e.getMessage().contains("conectar"), e.getMessage());
    }

    @Test
    @DisplayName("SSLException → mensaje de fallo TLS (excepción sintética, design D6/D8)")
    void mapeoTls() {
        var msg = HttpTool.falloRed(new javax.net.ssl.SSLException("handshake fallido"));
        assertTrue(msg.contains("TLS"), msg);
    }

    @Test
    @DisplayName("download: directorios intermedios, ruta y tamaño en la respuesta")
    void descargaConDirectoriosIntermedios(@TempDir Path tempDir) throws Exception {
        var destino = tempDir.resolve("sub").resolve("dir").resolve("fichero.bin");
        var out = tool.execute(Map.of(
                "action", "download", "url", url("/binario"),
                "path", destino.toString()));
        assertTrue(out.contains("Guardado en " + destino), out);
        assertTrue(out.contains("(10240 bytes)"), out);
        var bytes = Files.readAllBytes(destino);
        assertEquals(10_240, bytes.length);
        assertEquals((byte) (42 % 251), bytes[42]);
    }

    @Test
    @DisplayName("download sobre el límite → isError y sin fichero parcial")
    void descargaSobreLimite(@TempDir Path tempDir) {
        tool.maxDownloadBytes = 100_000; // límite probatorio (design D8)
        var destino = tempDir.resolve("parcial.bin");
        var e = assertThrows(RuntimeException.class, () -> tool.execute(Map.of(
                "action", "download", "url", url("/grandisimo"),
                "path", destino.toString())));
        assertTrue(e.getMessage().contains("100000 bytes"), e.getMessage());
        assertTrue(!Files.exists(destino), "no debe quedar fichero parcial");
    }

    @Test
    @DisplayName("download sobre 404 → isError con el código HTTP")
    void descarga404(@TempDir Path tempDir) {
        var e = assertThrows(RuntimeException.class, () -> tool.execute(Map.of(
                "action", "download", "url", url("/inexistente"),
                "path", tempDir.resolve("x.bin").toString())));
        assertTrue(e.getMessage().contains("404"), e.getMessage());
    }
}
