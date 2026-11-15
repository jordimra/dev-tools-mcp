package com.example.mcp;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Protocolo MCP sobre el servidor SDK oficial (change migrate-to-official-mcp-sdk,
 * tareas 4.1/4.2/4.3). Sesiones stdio completas contra
 * {@link McpServerFactory}: cada test alimenta {@code System.in}, deja que el
 * servidor SDK procese hasta EOF y comprueba las líneas JSON-RPC de stdout.
 *
 * Cubre la spec delta protocolo-mcp:
 * - Handshake: negociación de versión (3 escenarios de la spec).
 * - Gateo de ping/tools/* tras notifications/initialized.
 * - Robustez D-01 (P-06/P-09/P-10): -32700/-32602 con sesión viva.
 * - Errores: herramienta inexistente (isError:true), método desconocido (-32601).
 * - Límite de línea 16 MB (-32700 + sesión viva).
 */
class McpServerProtocolTest {

    private ByteArrayOutputStream outBuf;
    private ByteArrayOutputStream errBuf;
    private PrintStream origOut, origErr;
    private InputStream origIn;

    @BeforeEach
    void redirectStreams() {
        origOut = System.out;
        origErr = System.err;
        origIn  = System.in;
        outBuf  = new ByteArrayOutputStream();
        errBuf  = new ByteArrayOutputStream();
        System.setOut(new PrintStream(outBuf, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(errBuf, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreStreams() {
        System.setOut(origOut);
        System.setErr(origErr);
        System.setIn(origIn);
    }

    // -------------------------------------------------------------------------
    // Harness de sesión
    // -------------------------------------------------------------------------

    /** Línea `initialize` con la versión dada (null → sin campo protocolVersion). */
    private static String initialize(String protocolVersion) {
        var version = protocolVersion == null ? "" : "\"protocolVersion\":\"" + protocolVersion + "\",";
        return "{\"id\":0,\"method\":\"initialize\",\"params\":{"
                + version
                + "\"capabilities\":{},\"clientInfo\":{\"name\":\"test-client\",\"version\":\"0.0.0\"}}}";
    }

    private static final String INITIALIZED = "{\"method\":\"notifications/initialized\"}";

    private static final String PING_1 = "{\"id\":1,\"method\":\"ping\"}";
    private static final String TOOLS_LIST_1 = "{\"id\":1,\"method\":\"tools/list\"}";
    private static final String ECHO_HOLA_1 = "{\"id\":1,\"method\":\"tools/call\",\"params\":{"
            + "\"name\":\"echo\",\"arguments\":{\"message\":\"hola\"}}}";

    /**
     * Ejecuta una sesión stdio completa contra el servidor SDK con las líneas
     * dadas (sin handshake automático) y devuelve las líneas JSON-RPC de stdout.
     * El latch espera el drenado del guard (EOF con respuestas escritas, design D4).
     */
    private List<String> session(String... lines) throws Exception {
        System.setIn(new ByteArrayInputStream(
                String.join("\n", lines).getBytes(StandardCharsets.UTF_8)));
        var drained = new CountDownLatch(1);
        var bundle = McpServerFactory.create(System.in, System.out, Main.tools(), drained::countDown);
        try {
            drained.await();
            bundle.transport().closeGracefully().block();
        } finally {
            bundle.server().close();
        }
        return new String(outBuf.toByteArray(), StandardCharsets.UTF_8)
                .lines().filter(l -> !l.isBlank()).toList();
    }

    /** Handshake completo (2025-06-18) + las peticiones dadas. */
    private List<String> fullSession(String... requests) throws Exception {
        var lines = new java.util.ArrayList<>(List.of(initialize("2025-06-18"), INITIALIZED));
        lines.addAll(List.of(requests));
        return session(lines.toArray(new String[0]));
    }

    /** Busca la línea de respuesta con el id dado (los enteros llegan como Long en JsonUtil). */
    private Map<String, Object> byId(List<String> lines, long id) {
        for (String l : lines) {
            var m = JsonUtil.parseObject(l);
            if (Objects.equals(m.get("id"), id)) {
                return m;
            }
        }
        return null;
    }

    private Map<String, Object> firstWith(List<String> lines, String fragment) {
        for (String l : lines) {
            if (l.contains(fragment)) {
                return JsonUtil.parseObject(l);
            }
        }
        return null;
    }

    private Map<String, Object> error(Map<String, Object> message) {
        return (Map<String, Object>) message.get("error");
    }

    // -------------------------------------------------------------------------
    // 4.1 — Handshake: negociación de versión (spec delta)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Handshake: cliente propone versión soportada → se responde la misma")
    void negociacionVersionSoportada() throws Exception {
        var lines = session(initialize("2025-06-18"), INITIALIZED);
        var resp = byId(lines, 0);
        assertNotNull(resp, lines.toString());
        var result = (Map<String, Object>) resp.get("result");
        assertEquals("2025-06-18", result.get("protocolVersion"), result.toString());
        assertEquals("dev-tools-mcp", ((Map<String, Object>) result.get("serverInfo")).get("name"));
        assertEquals("2.0.0", ((Map<String, Object>) result.get("serverInfo")).get("version"));
    }

    @Test
    @DisplayName("Handshake: initialize con parámetros vacíos → versión máxima (2025-11-25)")
    void negociacionParamsVacios() throws Exception {
        var lines = session(initialize(null), INITIALIZED);
        var resp = byId(lines, 0);
        assertNotNull(resp, lines.toString());
        var result = (Map<String, Object>) resp.get("result");
        assertEquals("2025-11-25", result.get("protocolVersion"), result.toString());
    }

    @Test
    @DisplayName("Handshake: versión no soportada → versión máxima (2025-11-25)")
    void negociacionVersionNoSoportada() throws Exception {
        var lines = session(initialize("1999-01-01"), INITIALIZED);
        var resp = byId(lines, 0);
        assertNotNull(resp, lines.toString());
        var result = (Map<String, Object>) resp.get("result");
        assertEquals("2025-11-25", result.get("protocolVersion"), result.toString());
    }

    @Test
    @DisplayName("ping tras el handshake completo → resultado {}")
    void pingTrasHandshake() throws Exception {
        var lines = fullSession(PING_1);
        var resp = byId(lines, 1);
        assertNotNull(resp, lines.toString());
        assertEquals(Map.of(), resp.get("result"), resp.toString());
    }

    // -------------------------------------------------------------------------
    // 4.1 — Gateo de operaciones tras el handshake (spec delta)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("tools/list tras el handshake completo → 33 herramientas con inputSchema")
    void toolsListTrasHandshake() throws Exception {
        var lines = fullSession(TOOLS_LIST_1);
        var resp = byId(lines, 1);
        assertNotNull(resp, lines.toString());
        var result = (Map<String, Object>) resp.get("result");
        var tools = (List<Map<String, Object>>) result.get("tools");
        // change add-yaml-tool (delta protocolo-mcp, design D5): 33 herramientas
        // (31 línea base + http de add-http-tool + yaml).
        assertEquals(33, tools.size(), "deben ser las 33 herramientas: " + tools.size());
        var nombres = tools.stream().map(t -> (String) t.get("name")).toList();
        assertTrue(nombres.contains("echo"), nombres.toString());
        assertTrue(nombres.contains("browser"), nombres.toString());
        assertTrue(nombres.contains("http"), nombres.toString());
        assertTrue(nombres.contains("yaml"), nombres.toString());
        assertTrue(tools.stream().allMatch(t -> t.get("inputSchema") instanceof Map), "falta inputSchema");
    }

    @Test
    @DisplayName("Gate: tools/list y ping antes de notifications/initialized → sin respuesta de éxito")
    void gateAntesDeInitialized() throws Exception {
        var lines = session(initialize("2025-06-18"), TOOLS_LIST_1,
                "{\"id\":3,\"method\":\"ping\"}");
        assertNotNull(byId(lines, 0), "initialize debe responder: " + lines);
        assertTrue(lines.stream().noneMatch(l -> l.contains("\"tools\":[")),
                "tools/list no debe responder la lista sin initialized: " + lines);
        var ping = byId(lines, 3);
        if (ping != null) {
            assertNull(ping.get("result"), "ping no debe responder éxito sin initialized: " + ping);
        }
    }

    // -------------------------------------------------------------------------
    // 4.2 — Regresión D-01 y robustez (P-06, P-09, P-10, herramienta, -32601)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("P-06: línea no-JSON → -32700 con id null y la sesión sigue viva")
    void lineaNoJsonSesionViva() throws Exception {
        var lines = fullSession("esto no es json", ECHO_HOLA_1);
        var err = firstWith(lines, "\"code\":-32700");
        assertNotNull(err, "debe haber -32700: " + lines);
        assertNull(err.get("id"), err.toString());
        var resp = byId(lines, 1);
        assertNotNull(resp, "la sesión debe seguir viva: " + lines);
        assertTrue(resp.containsKey("result"), resp.toString());
    }

    @Test
    @DisplayName("P-09: tools/call con arguments no-objeto → -32602 y sesión viva")
    void p09_argumentsNotObject() throws Exception {
        var lines = fullSession(
                "{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":[\"x\"]}}",
                ECHO_HOLA_1.replace("\"id\":1", "\"id\":2"));
        var err = byId(lines, 1);
        assertNotNull(err, lines.toString());
        assertEquals(-32602L, error(err).get("code"), err.toString());
        assertTrue(((String) error(err).get("message")).contains("arguments"), err.toString());
        var resp = byId(lines, 2);
        assertNotNull(resp, "la sesión debe seguir viva: " + lines);
        assertTrue(resp.containsKey("result"), resp.toString());
    }

    @Test
    @DisplayName("P-10: tools/call con params no-objeto → -32602 y sesión viva")
    void p10_paramsNotObject() throws Exception {
        var lines = fullSession(
                "{\"id\":1,\"method\":\"tools/call\",\"params\":[1]}",
                ECHO_HOLA_1.replace("\"id\":1", "\"id\":2"));
        var err = byId(lines, 1);
        assertNotNull(err, lines.toString());
        assertEquals(-32602L, error(err).get("code"), err.toString());
        var resp = byId(lines, 2);
        assertNotNull(resp, "la sesión debe seguir viva: " + lines);
        assertTrue(resp.containsKey("result"), resp.toString());
    }

    @Test
    @DisplayName("Herramienta inexistente → resultado isError:true (no error JSON-RPC)")
    void herramientaInexistente() throws Exception {
        var lines = fullSession(
                "{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"noexiste\",\"arguments\":{}}}");
        var resp = byId(lines, 1);
        assertNotNull(resp, lines.toString());
        var result = (Map<String, Object>) resp.get("result");
        assertEquals(Boolean.TRUE, result.get("isError"), result.toString());
        var content = (List<Map<String, Object>>) result.get("content");
        assertEquals("Herramienta no encontrada: noexiste", content.get(0).get("text"), result.toString());
    }

    @Test
    @DisplayName("Método desconocido → -32601 con el nombre del método (texto del SDK)")
    void metodoDesconocido() throws Exception {
        var lines = fullSession("{\"id\":7,\"method\":\"metodo_desconocido\"}");
        var err = byId(lines, 7);
        assertNotNull(err, lines.toString());
        assertEquals(-32601L, error(err).get("code"), err.toString());
        assertTrue(((String) error(err).get("message")).contains("metodo_desconocido"), err.toString());
    }

    @Test
    @DisplayName("Éxito de tools/call: content de texto con isError:false (regresión baseline)")
    void exitoEcho() throws Exception {
        var lines = fullSession(ECHO_HOLA_1);
        var resp = byId(lines, 1);
        assertNotNull(resp, lines.toString());
        var result = (Map<String, Object>) resp.get("result");
        assertEquals(Boolean.FALSE, result.get("isError"), result.toString());
        var content = (List<Map<String, Object>>) result.get("content");
        assertEquals("text", content.get(0).get("type"), result.toString());
        assertEquals("hola", content.get(0).get("text"), result.toString());
    }

    // -------------------------------------------------------------------------
    // 4.3 — Límite de longitud de línea (spec delta)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Línea >16 MB → -32700 con id null y la sesión continúa")
    void lineaMayor16MB() throws Exception {
        String gigante = "{" + "\"x\":\"" + "a".repeat(16 * 1024 * 1024) + "\"}";
        assertTrue(gigante.length() > 16 * 1024 * 1024);
        var lines = fullSession(gigante, PING_1);
        var err = firstWith(lines, "\"code\":-32700");
        assertNotNull(err, "debe haber -32700");
        assertNull(err.get("id"), err.toString());
        var resp = byId(lines, 1);
        assertNotNull(resp, "la sesión debe continuar: " + (resp == null ? lines : ""));
        assertEquals(Map.of(), resp.get("result"), resp.toString());
    }
}
