package com.example.mcp.tools;

import com.example.mcp.Tool;
import java.util.*;

/**
 * Herramienta de ejemplo: devuelve información básica del sistema.
 * Muestra cómo una herramienta puede no requerir argumentos.
 */
public class SystemInfoTool implements Tool {

    @Override
    public String name() {
        return "system_info";
    }

    @Override
    public String description() {
        return "Devuelve información básica del sistema donde se ejecuta el servidor MCP.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        // Sin argumentos obligatorios
        return Map.of(
            "type",       "object",
            "properties", Map.of()
        );
    }

    @Override
    public String execute(Map<String, Object> arguments) {
        Runtime rt = Runtime.getRuntime();
        long totalMb = rt.totalMemory() / (1024 * 1024);
        long freeMb  = rt.freeMemory()  / (1024 * 1024);
        long usedMb  = totalMb - freeMb;

        return String.format(
            """
            OS:          %s %s (%s)
            Java:        %s (%s)
            Procesadores:%d
            Memoria:     %d MB usados / %d MB totales
            """,
            System.getProperty("os.name"),
            System.getProperty("os.version"),
            System.getProperty("os.arch"),
            System.getProperty("java.version"),
            System.getProperty("java.vendor"),
            rt.availableProcessors(),
            usedMb,
            totalMb
        );
    }
}
