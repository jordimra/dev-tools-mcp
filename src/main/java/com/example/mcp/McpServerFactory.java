package com.example.mcp;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Fábrica del servidor MCP sobre el SDK oficial (change
 * migrate-to-official-mcp-sdk, design D4).
 *
 * Monta el transporte stdio del SDK sobre el {@link StdioProtocolGuard}
 * (que conserva las semánticas de línea base ante líneas que el SDK
 * rechazaria) y registra las {@link Tool} del proyecto mediante
 * {@link ToolAdapter}.
 *
 * El guard y el transporte escriben sobre el mismo {@code OutputStream}
 * (stdout): cada escritura es una línea completa y PrintStream sincroniza
 * cada llamada, de modo que las respuestas no se entrelazan (design D2/R3).
 */
public final class McpServerFactory {

    private McpServerFactory() {
    }

    /** Servidor y su transporte stdio (el transporte sirve para esperar el fin de sesión). */
    public record ServerBundle(McpSyncServer server, StdioServerTransportProvider transport) {
    }

    /**
     * Construye el servidor. Tras {@code build()} el transporte arranca a leer
     * de inmediato en un hilo no-daemon propio del SDK, que además mantiene el
     * JVM vivo mientras stdin no llega a EOF.
     *
     * <p><b>Importante (semántica SDK 2.1.0, design D4 corregido):</b>
     * {@code transport.closeGracefully()} es un cierre <i>activo</i> de la
     * sesión, no una espera de fin de sesión: no se debe llamar antes de que
     * stdin alcance EOF. El flujo correcto es:
     * <ol>
     *   <li>esperar {@code onDrained} (lo dispara el guard cuando entrega el
     *       EOF al SDK, ya con todas las respuestas escritas: hold de EOF),</li>
     *   <li>luego {@code transport.closeGracefully().block()} para limpiar los
     *       schedulers del SDK (hilos no-daemon) y permitir la salida del JVM,</li>
     *   <li>por último {@code server.close()}.</li>
     * </ol>
     *
     * @param stdin  entrada estándar (el guard la envuelve; el SDK no la ve cruda)
     * @param stdout salida estándar; el guard (errores de protocolo) y el SDK
     *               (respuestas) escriben sobre el mismo objeto (design D2/R3)
     * @param tools  herramientas a registrar (no se modifican)
     * @param onDrained callback invocado una vez al drenar el EOF (en el hilo de
     *               lectura del SDK, con las respuestas ya escritas); no debe
     *               bloquear. Con {@code null} el EOF se entrega sin hold (tests)
     */
    public static ServerBundle create(InputStream stdin, OutputStream stdout,
                                      Collection<Tool> tools, Runnable onDrained) {
        Set<String> toolNames = tools.stream().map(Tool::name).collect(Collectors.toUnmodifiableSet());
        var guard = new StdioProtocolGuard(stdin, stdout, toolNames, onDrained);
        var mapper = McpJsonDefaults.getMapper();
        var transport = new StdioServerTransportProvider(mapper, guard, guard.output());
        var adapter = new ToolAdapter();
        var specs = tools.stream().map(adapter::adapt)
                .toArray(McpServerFeatures.SyncToolSpecification[]::new);
        var server = McpServer.sync(transport)
                .serverInfo("dev-tools-mcp", "2.0.0")
                .capabilities(new McpSchema.ServerCapabilities(null, null, null, null, null,
                        new McpSchema.ServerCapabilities.ToolCapabilities(null)))
                .validateToolInputs(false)
                .tools(specs)
                .build();
        return new ServerBundle(server, transport);
    }
}
