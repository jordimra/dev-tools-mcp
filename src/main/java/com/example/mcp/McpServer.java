package com.example.mcp;

import java.io.*;
import java.util.*;

/**
 * Servidor MCP sobre STDIO.
 *
 * Implementa el subconjunto del protocolo necesario para un servidor
 * de herramientas (tools-only):
 *   - initialize / notifications/initialized
 *   - ping
 *   - tools/list
 *   - tools/call
 *
 * No tiene dependencias externas: solo Java 21 estándar.
 *
 * Uso:
 *   McpServer server = new McpServer("mi-servidor", "1.0.0");
 *   server.addTool(new MiHerramienta());
 *   server.run();
 */
public class McpServer {

    private static final String PROTOCOL_VERSION = "2025-06-18";

    private final String serverName;
    private final String serverVersion;
    private final Map<String, Tool> tools = new LinkedHashMap<>();

    // Escritura sincronizada: stdout debe recibir una línea por mensaje
    private final PrintStream out;

    public McpServer(String serverName, String serverVersion) {
        this.serverName    = serverName;
        this.serverVersion = serverVersion;
        this.out           = System.out;
    }

    public McpServer addTool(Tool tool) {
        tools.put(tool.name(), tool);
        return this;
    }

    // -------------------------------------------------------------------------
    // Bucle principal
    // -------------------------------------------------------------------------

    public void run() {
        // Los logs NUNCA van a stdout (el protocolo lo reserva para mensajes JSON).
        // Redirigir stdout del sistema al stderr para evitar contaminación accidental.
        PrintStream sysErr = System.err;

        try (var reader = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.strip();
                if (line.isEmpty()) continue;
                try {
                    handleMessage(line, sysErr);
                } catch (Exception e) {
                    // D-01 / R-05: ningún mensaje debe terminar el proceso.
                    // Se loguea y se sigue sirviendo (spec protocolo-mcp).
                    sysErr.println("[MCP] Error interno procesando mensaje: " + e);
                }
            }
        } catch (IOException e) {
            sysErr.println("[MCP] Error leyendo stdin: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Dispatch
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private void handleMessage(String raw, PrintStream log) {
        Map<String, Object> req;
        try {
            req = JsonUtil.parseObject(raw);
        } catch (Exception e) {
            sendError(null, -32700, "Parse error: " + e.getMessage());
            return;
        }

        Object id     = req.get("id");     // null en notificaciones
        String method = (String) req.get("method");

        // D-01 (P-10): 'params' debe ser un objeto JSON; si no, -32602.
        Object rawParams = req.get("params");
        if (rawParams != null && !(rawParams instanceof Map)) {
            if (id != null) sendError(id, -32602, "Invalid params: 'params' debe ser un objeto JSON");
            else log.println("[MCP] Notificación descartada (params inválidos): " + method);
            return;
        }
        Map<String, Object> params = (Map<String, Object>) rawParams;

        if (method == null) {
            if (id != null) sendError(id, -32600, "Falta 'method'");
            return;
        }

        // Las notificaciones (sin id) se ignoran silenciosamente
        // salvo que queramos logearlas.
        if (id == null) {
            log.println("[MCP] Notificación recibida: " + method);
            return;
        }

        switch (method) {
            case "initialize"  -> handleInitialize(id, params);
            case "ping"        -> sendResult(id, Map.of());
            case "tools/list"  -> handleToolsList(id);
            case "tools/call"  -> handleToolsCall(id, params, log);
            default            -> sendError(id, -32601, "Método no soportado: " + method);
        }
    }

    // -------------------------------------------------------------------------
    // Handlers de cada método
    // -------------------------------------------------------------------------

    private void handleInitialize(Object id, Map<String, Object> params) {
        // Negociación de versión: el spec dice que el servidor puede
        // responder con la versión que soporte. Para simplicidad
        // respondemos siempre con la nuestra.
        var result = new LinkedHashMap<String, Object>();
        result.put("protocolVersion", PROTOCOL_VERSION);
        result.put("capabilities", Map.of("tools", Map.of()));
        result.put("serverInfo", Map.of(
            "name",    serverName,
            "version", serverVersion
        ));
        sendResult(id, result);
    }

    private void handleToolsList(Object id) {
        var toolList = new ArrayList<Map<String, Object>>();
        for (Tool tool : tools.values()) {
            var entry = new LinkedHashMap<String, Object>();
            entry.put("name",        tool.name());
            entry.put("description", tool.description());
            entry.put("inputSchema", tool.inputSchema());
            toolList.add(entry);
        }
        sendResult(id, Map.of("tools", toolList));
    }

    private void handleToolsCall(Object id, Map<String, Object> params, PrintStream log) {
        Object rawName = params.get("name");
        if (rawName != null && !(rawName instanceof String)) {
            sendError(id, -32602, "Invalid params: 'name' debe ser un string");
            return;
        }
        String toolName = (String) rawName;

        // D-01 (P-09): 'arguments' debe ser un objeto JSON; si no, -32602.
        Object rawArguments = params.get("arguments");
        if (rawArguments != null && !(rawArguments instanceof Map)) {
            sendError(id, -32602, "Invalid params: 'arguments' debe ser un objeto JSON");
            return;
        }
        Map<String, Object> arguments = (Map<String, Object>) rawArguments;

        if (toolName == null) {
            sendError(id, -32602, "Falta 'name' en tools/call");
            return;
        }

        Tool tool = tools.get(toolName);
        if (tool == null) {
            sendToolError(id, "Herramienta no encontrada: " + toolName);
            return;
        }

        try {
            String output = tool.execute(arguments);
            var content = List.of(Map.of("type", "text", "text", output));
            sendResult(id, Map.of("content", content, "isError", false));
        } catch (Exception e) {
            log.println("[MCP] Error ejecutando '" + toolName + "': " + e.getMessage());
            var content = List.of(Map.of("type", "text", "text", e.getMessage()));
            sendResult(id, Map.of("content", content, "isError", true));
        }
    }

    // -------------------------------------------------------------------------
    // Envío de respuestas
    // -------------------------------------------------------------------------

    private void sendResult(Object id, Object result) {
        var response = new LinkedHashMap<String, Object>();
        response.put("jsonrpc", "2.0");
        response.put("id",      id);
        response.put("result",  result);
        writeLine(JsonUtil.toJson(response));
    }

    private void sendError(Object id, int code, String message) {
        var response = new LinkedHashMap<String, Object>();
        response.put("jsonrpc", "2.0");
        response.put("id",      id);
        response.put("error",   Map.of("code", code, "message", message));
        writeLine(JsonUtil.toJson(response));
    }

    /** Error de herramienta (a nivel de protocolo, no de JSON-RPC). */
    private void sendToolError(Object id, String message) {
        var content = List.of(Map.of("type", "text", "text", message));
        sendResult(id, Map.of("content", content, "isError", true));
    }

    private synchronized void writeLine(String json) {
        out.println(json);
        out.flush();
    }
}
