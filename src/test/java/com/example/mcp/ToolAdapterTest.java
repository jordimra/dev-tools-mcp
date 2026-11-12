package com.example.mcp;

import com.example.mcp.tools.EchoTool;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Adaptador Tool → SyncToolSpecification (design D3, change
 * migrate-to-official-mcp-sdk): semántica de resultados del baseline
 * (texto + isError), argumentos nulos permitidos y serialización de ejecuciones.
 */
class ToolAdapterTest {

    private ToolAdapter adapter;

    @BeforeEach
    void setup() {
        adapter = new ToolAdapter();
    }

    private McpSchema.CallToolResult invoke(Tool tool, String name, Map<String, Object> args) {
        var spec = adapter.adapt(tool);
        return spec.callHandler().apply(null, new McpSchema.CallToolRequest(name, args));
    }

    @Test
    @DisplayName("Éxito → contenido de texto único con isError:false")
    void exito() {
        var result = invoke(new EchoTool(), "echo", Map.of("message", "hola"));
        var content = result.content();
        assertEquals(1, content.size());
        assertEquals("hola", ((McpSchema.TextContent) content.get(0)).text());
        assertEquals(Boolean.FALSE, result.isError());
    }

    @Test
    @DisplayName("Excepción de la herramienta → isError:true con el mensaje (no error JSON-RPC)")
    void excepcion() {
        var tool = stub("boom", args -> {
            throw new IllegalStateException("fallo simulado");
        });
        var result = invoke(tool, "boom", Map.of());
        assertTrue(result.isError(), "isError debe ser true");
        assertEquals("fallo simulado", ((McpSchema.TextContent) result.content().get(0)).text());
    }

    @Test
    @DisplayName("Excepción sin mensaje → texto no vacío (toString)")
    void excepcionSinMensaje() {
        var tool = stub("nulo", args -> {
            throw new RuntimeException();
        });
        var result = invoke(tool, "nulo", Map.of());
        assertTrue(result.isError());
        assertFalse(((McpSchema.TextContent) result.content().get(0)).text().isBlank());
    }

    @Test
    @DisplayName("Argumentos nulos se entregan a la herramienta tal cual (baseline)")
    void argumentosNulos() {
        Map<String, Object>[] recibidos = new Map[1];
        var tool = stub("nullargs", args -> {
            recibidos[0] = args;
            return "ok";
        });
        var result = invoke(tool, "nullargs", null);
        assertNull(recibidos[0], "el tool debe recibir null cuando no hay argumentos");
        assertEquals(Boolean.FALSE, result.isError());
    }

    @Test
    @DisplayName("Nombre, descripción y schema se pasan tal cual al registro del SDK")
    void schemaPasoTalCual() {
        var schema = Map.<String, Object>of("type", "object", "properties", Map.of());
        var tool = new Tool() {
            public String name() { return "mi_tool"; }
            public String description() { return "hace algo"; }
            public Map<String, Object> inputSchema() { return schema; }
            public String execute(Map<String, Object> args) { return ""; }
        };
        var spec = adapter.adapt(tool);
        assertEquals("mi_tool", spec.tool().name());
        assertEquals("hace algo", spec.tool().description());
        assertEquals(schema, spec.tool().inputSchema());
        assertNotNull(spec.callHandler());
    }

    @Test
    @DisplayName("Ejecuciones simultáneas se serializan (bucle monohilo del baseline)")
    void serializacion() throws Exception {
        var tool = stub("lento", args -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "ok";
        });

        var spec = adapter.adapt(tool);
        var executor = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(1);
            Future<McpSchema.CallToolResult> f1 = executor.submit(() -> {
                ready.await();
                return spec.callHandler().apply(null, new McpSchema.CallToolRequest("lento", Map.of()));
            });
            Future<McpSchema.CallToolResult> f2 = executor.submit(() -> {
                ready.await();
                return spec.callHandler().apply(null, new McpSchema.CallToolRequest("lento", Map.of()));
            });
            ready.countDown();
            long t0 = System.nanoTime();
            f1.get();
            f2.get();
            long totalMs = (System.nanoTime() - t0) / 1_000_000;
            // Dos ejecuciones de 300 ms serializadas: el total debe superar la suma.
            assertTrue(totalMs >= 550, "ejecuciones no serializadas: total=" + totalMs + " ms");
        } finally {
            executor.shutdownNow();
        }
    }

    /** Herramienta de prueba con comportamiento configurable. */
    private static Tool stub(String name, java.util.function.Function<Map<String, Object>, String> body) {
        return new Tool() {
            public String name() { return name; }
            public String description() { return "stub"; }
            public Map<String, Object> inputSchema() { return Map.of("type", "object"); }
            public String execute(Map<String, Object> args) { return body.apply(args); }
        };
    }
}
