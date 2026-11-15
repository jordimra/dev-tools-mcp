package com.example.mcp.tools;

import com.example.mcp.Tool;
import com.example.mcp.ToolArgs;
import java.util.*;

/**
 * Herramienta de ejemplo: devuelve el mensaje tal cual.
 * Sirve para verificar que el servidor funciona correctamente.
 */
public class EchoTool implements Tool {

    @Override
    public String name() {
        return "echo";
    }

    @Override
    public String description() {
        return "Devuelve el texto que se le pasa, sin modificarlo. Útil para pruebas.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", Map.of(
                "message", Map.of(
                    "type",        "string",
                    "description", "El texto a devolver"
                )
            ),
            "required", List.of("message")
        );
    }

    @Override
    public String execute(Map<String, Object> arguments) {
        // Wording línea base P-08: «Falta el argumento 'message'».
        return ToolArgs.requiredStr(arguments, "message");
    }
}
