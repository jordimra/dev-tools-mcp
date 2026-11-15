package com.example.mcp;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adaptador del núcleo: convierte una {@link Tool} del proyecto en una
 * {@link McpServerFeatures.SyncToolSpecification} del SDK oficial
 * (change migrate-to-official-mcp-sdk, design D3).
 *
 * Las herramientas no se modifican: el schema se pasa tal cual y los
 * argumentos se entregan como los entrega el SDK (`Map` o null). Los tools
 * leen enteros vía `Number`, indiferente al tipo concreto (Integer/Long).
 *
 * Semánticas conservadas del baseline:
 *   - Éxito → único contenido de texto con `isError:false` (ausente).
 *   - Excepción → resultado con `isError:true` y el mensaje; la sesión sigue.
 *   - Ejecuciones serializadas por lock (bucle monohilo, R-06).
 *   - Log por petición en stderr (nombre de herramienta, duración en ms,
 *     ok/error; sin id JSON-RPC) — add-request-logging-smoke D1.
 */
public class ToolAdapter {

    private static final Logger logger = LoggerFactory.getLogger(ToolAdapter.class);

    /** Serializa la ejecución de herramientas (bucle monohilo del baseline). */
    private final Object executionLock = new Object();

    /** Adapta una herramienta al formato de registro del SDK. */
    public McpServerFeatures.SyncToolSpecification adapt(Tool tool) {
        McpSchema.Tool spec = McpSchema.Tool.builder(tool.name(), tool.inputSchema())
                .description(tool.description())
                .build();
        return new McpServerFeatures.SyncToolSpecification(spec, (exchange, request) -> {
            synchronized (executionLock) {
                long startNanos = System.nanoTime();
                try {
                    String output = tool.execute(request.arguments());
                    long ms = (System.nanoTime() - startNanos) / 1_000_000L;
                    // Log por petición en stderr (add-request-logging-smoke D1):
                    // sin id JSON-RPC (el handler del SDK no lo expone).
                    logger.info("[MCP] tools/call {} → ok en {} ms", tool.name(), ms);
                    return McpSchema.CallToolResult.builder()
                            .addTextContent(output == null ? "" : output)
                            .build();
                } catch (Exception e) {
                    long ms = (System.nanoTime() - startNanos) / 1_000_000L;
                    // Errores de herramienta: resultado isError:true (no error JSON-RPC).
                    logger.error("[MCP] tools/call {} → error en {} ms: {}", tool.name(), ms, e.getMessage());
                    String message = e.getMessage() != null ? e.getMessage() : e.toString();
                    return McpSchema.CallToolResult.builder()
                            .addTextContent(message)
                            .isError(Boolean.TRUE)
                            .build();
                }
            }
        });
    }
}
