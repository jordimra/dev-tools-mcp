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
                try {
                    String output = tool.execute(request.arguments());
                    return McpSchema.CallToolResult.builder()
                            .addTextContent(output == null ? "" : output)
                            .build();
                } catch (Exception e) {
                    // Errores de herramienta: resultado isError:true (no error JSON-RPC).
                    logger.error("Error ejecutando '{}': {}", tool.name(), e.getMessage());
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
