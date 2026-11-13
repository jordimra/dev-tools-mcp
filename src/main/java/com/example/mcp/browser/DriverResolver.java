package com.example.mcp.browser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Resolución del ejecutable del driver (spec «Resolución del ejecutable del
 * driver»): orden fijo
 *
 *   1. `driver_path` explícito en `start`
 *   2. directorio `driver/` junto al directorio de trabajo del servidor
 *      (`chromedriver` / `msedgedriver` / `geckodriver`, con `.exe` en Windows)
 *   3. `PATH` del sistema
 *
 * Si no se resuelve, lanza con la lista de ubicaciones probadas.
 */
public final class DriverResolver {

    private DriverResolver() {
    }

    /** Nombre base del driver según el navegador. */
    public static String baseName(String browser) {
        return switch (browser) {
            case "chrome"  -> "chromedriver";
            case "edge"    -> "msedgedriver";
            case "firefox" -> "geckodriver";
            default -> throw new IllegalArgumentException("Navegador no soportado: " + browser
                + " (válidos: chrome, edge, firefox)");
        };
    }

    /**
     * Resuelve el ejecutable del driver del navegador indicado.
     *
     * @param browser    navegador: "chrome", "edge" o "firefox"
     * @param driverPath ruta explícita opcional (prioridad máxima)
     * @param workDir    directorio de trabajo del servidor (base de `driver/`)
     * @throws IllegalArgumentException si no se resuelve, listando las ubicaciones probadas
     */
    public static Path resolve(String browser, String driverPath, Path workDir) {
        String base = baseName(browser);
        boolean win = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
            .contains("win");
        String ext = win ? ".exe" : "";
        List<String> tried = new ArrayList<>();

        // 1) driver_path explícito
        if (driverPath != null && !driverPath.isBlank()) {
            Path p = Path.of(driverPath.trim());
            tried.add(p.toString());
            if (Files.isRegularFile(p)) return p.toAbsolutePath();
            throw notFound(browser, tried);
        }

        // 2) driver/ junto al directorio de trabajo del servidor
        Path local = workDir.resolve("driver").resolve(base + ext);
        tried.add(local.toString());
        if (Files.isRegularFile(local)) return local.toAbsolutePath();

        // 3) PATH
        String pathVar = System.getenv("PATH");
        if (pathVar != null) {
            for (String dir : pathVar.split(java.io.File.pathSeparator)) {
                if (dir.isEmpty()) continue;
                Path p = Path.of(dir, base + ext);
                if (Files.isRegularFile(p)) return p.toAbsolutePath();
            }
            tried.add(base + ext + " en PATH");
        }
        throw notFound(browser, tried);
    }

    private static IllegalArgumentException notFound(String browser, List<String> tried) {
        return new IllegalArgumentException("Driver de " + browser + " no encontrado. "
            + "Ubicación(s) probada(s): " + String.join(" · ", tried));
    }
}
