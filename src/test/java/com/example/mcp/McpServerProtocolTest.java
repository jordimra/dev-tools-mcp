package com.example.mcp;

import com.example.mcp.tools.EchoTool;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Robustez del protocolo — regresión D-01 (DEC-1, spec protocolo-mcp
 * «Parámetros de tipo incorrecto no deben interrumpir la sesión»).
 *
 * Ejecuta sesiones stdio completas contra McpServer y comprueba que un
 * params/arguments no-objeto responde -32602 sin matar el proceso.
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

    /** Ejecuta una sesión stdio completa y devuelve las líneas JSON-RPC de stdout. */
    private List<String> session(String... requests) {
        System.setIn(new ByteArrayInputStream(
            String.join("\n", requests).getBytes(StandardCharsets.UTF_8)));
        // McpServer captura System.out en el constructor: se crea tras la redirección.
        new McpServer("test-server", "0.0.0")
            .addTool(new EchoTool())
            .run();
        return new String(outBuf.toByteArray(), StandardCharsets.UTF_8)
            .lines().filter(l -> !l.isBlank()).toList();
    }

    @Test
    @DisplayName("P-09: arguments no-objeto → -32602 y la sesión sigue viva")
    void p09_argumentsNotObject() {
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
    void p10_paramsNotObject() {
        var lines = session(
            "{\"id\":1,\"method\":\"tools/call\",\"params\":[1]}",
            "{\"id\":2,\"method\":\"ping\"}");

        assertEquals(2, lines.size(), "deben responder ambas peticiones: " + lines);
        assertTrue(lines.get(0).contains("\"code\":-32602"), lines.get(0));
        assertTrue(lines.get(1).contains("\"result\":{}"), lines.get(1));
    }

    @Test
    @DisplayName("Camino feliz: echo con objeto válido sigue funcionando")
    void happyPathEcho() {
        var lines = session(
            "{\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"echo\",\"arguments\":{\"message\":\"hola\"}}}");

        assertEquals(1, lines.size(), lines.toString());
        assertTrue(lines.get(0).contains("\"isError\":false"), lines.get(0));
        assertTrue(lines.get(0).contains("hola"), lines.get(0));
    }
}
