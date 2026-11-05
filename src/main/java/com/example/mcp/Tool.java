package com.example.mcp;

import java.util.Map;

/**
 * Contrato que debe implementar cualquier herramienta MCP.
 */
public interface Tool {

    /** Nombre único de la herramienta (el que verá el LLM). */
    String name();

    /** Descripción en lenguaje natural de lo que hace. */
    String description();

    /**
     * JSON Schema del objeto de argumentos que acepta la herramienta.
     * Devuelve la representación como Map (se serializa con JsonUtil).
     */
    Map<String, Object> inputSchema();

    /**
     * Ejecuta la herramienta con los argumentos dados.
     *
     * @param arguments  Mapa de argumentos parseados del JSON (pueden ser null)
     * @return Resultado en texto plano (o JSON si la herramienta lo necesita)
     */
    String execute(Map<String, Object> arguments);
}
