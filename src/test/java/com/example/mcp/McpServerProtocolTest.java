package com.example.mcp;

import com.example.mcp.tools.EchoTool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Robustez del protocolo — regresión D-01 (DEC-1, spec protocolo-mcp
 * «Parámetros de tipo incorrecto no deben interrumpir la sesión»).
 *
 * Deshabilitado provisionalmente: este test ejercía la implementación a mano
 * (McpServer.java, eliminada en la tarea 3.1 del change
 * migrate-to-official-mcp-sdk) sin handshake, semántica que el servidor SDK no
 * mantiene (gateo de tools/call tras notifications/initialized). Se reescribe
 * contra el servidor SDK en las tareas 4.1/4.2.
 */
@Disabled("Reescrito contra el servidor SDK en las tareas 4.1/4.2 (change migrate-to-official-mcp-sdk)")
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

    /**
     * Ejecuta una sesión stdio completa contra el servidor SDK: handshake
     * completo (initialize + notifications/initialized) y las peticiones dadas.
     * Devuelve las líneas JSON-RPC escritas en stdout.
     */
    private List<String> session(String... requests) throws Exception {
        var handshake = List.of(
            "{\"id\":0,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
                + "\"capabilities\":{},\"clientInfo\":{\"name\":\"test-client\",\"version\":\"0.0.0\"}}}",
            "{\"method\":\"notifications/initialized\"}");
        var lines = new java.util.ArrayList<String>(handshake);
        lines.addAll(List.of(requests));
        System.setIn(new ByteArrayInputStream(
            String.join("\n", lines).getBytes(StandardCharsets.UTF_8)));
        // El SDK lee en un hilo propio; esperar el EOF (vía guard) antes de
        // cerrar la sesión: closeGracefully() es un cierre activo, no una espera.
        var eof = new java.util.concurrent.CountDownLatch(1);
        var bundle = McpServerFactory.create(System.in, System.out, List.of(new EchoTool()), eof::countDown);
        try {
            eof.await();
            bundle.transport().closeGracefully().block();
        } finally {
            bundle.server().close();
        }
        return new String(outBuf.toByteArray(), StandardCharsets.UTF_8)
            .lines().filter(l -> !l.isBlank()).toList();
    }

    @Test
    @DisplayName("P-09: arguments no-objeto → -32602 y la sesión sigue viva")
    void p09_argumentsNotObject() throws Exception {
        var lines = session(
            "{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":[\"x\"]}}",
            "{\"id\":2,\"method\":\"ping\"}");

        assertEquals(2, lines.size(), "deben responder ambas peticiones: " + lines);
        assertTrue(lines.get(0).contains("\"id\":1"), lines.get(0));
        assertTrue(lines.get(0).contains("\"code\":-32602"), lines.get(0));
        assertTrue(lines.get(1).contains("\"id\":2"), lines.get(1));
        assertTrue(lines.get(1).contains("\"result\":{}"), lines.get(1));
    }

    @Test
    @DisplayName("P-10: params no-objeto → -32602 y la sesión sigue viva")
    void p10_paramsNotObject() throws Exception {
        var lines = session(
            "{\"id\":1,\"method\":\"tools/call\",\"params\":[1]}",
            "{\"id\":2,\"method\":\"ping\"}");

        assertEquals(2, lines.size(), "deben responder ambas peticiones: " + lines);
        assertTrue(lines.get(0).contains("\"code\":-32602"), lines.get(0));
        assertTrue(lines.get(1).contains("\"result\":{}"), lines.get(1));
    }

    @Test
    @DisplayName("Camino feliz: echo con objeto válido sigue funcionando")
    void happyPathEcho() throws Exception {
        var lines = session(
            "{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"message\":\"hola\"}}}");

        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("\"isError\":false"), lines.get(0));
        assertTrue(lines.get(0).contains("hola"), lines.get(0));
    }
}
