package com.example.mcp.browser;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de {@link DriverResolver} con ficheros sintéticos en {@code @TempDir}
 * (spec «Resolución del ejecutable del driver»).
 */
class DriverResolverTest {

    @TempDir
    Path tmp;

    private static String ext() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
            .contains("win") ? ".exe" : "";
    }

    private Path driverFile(Path dir, String base) throws IOException {
        Path p = dir.resolve(base + ext());
        Files.createDirectories(p.getParent());
        Files.writeString(p, "driver falso");
        return p;
    }

    @Test
    @DisplayName("baseName: nombre base del driver por navegador")
    void baseNames() {
        assertEquals("chromedriver", DriverResolver.baseName("chrome"));
        assertEquals("msedgedriver", DriverResolver.baseName("edge"));
        assertEquals("geckodriver", DriverResolver.baseName("firefox"));
        assertThrows(IllegalArgumentException.class, () -> DriverResolver.baseName("safari"));
    }

    @Test
    @DisplayName("driver/ junto al workDir: se resuelve sin driver_path")
    void resolvesFromDriverDir(@TempDir Path workDir) throws IOException {
        Path exe = driverFile(workDir.resolve("driver"), "chromedriver");
        Path resolved = DriverResolver.resolve("chrome", null, workDir);
        assertEquals(exe.toAbsolutePath(), resolved);
    }

    @Test
    @DisplayName("driver_path explícito: tiene prioridad sobre driver/")
    void explicitPathWins(@TempDir Path workDir) throws IOException {
        driverFile(workDir.resolve("driver"), "geckodriver");
        Path custom = driverFile(workDir.resolve("custom"), "geckodriver");
        Path resolved = DriverResolver.resolve("firefox", custom.toString(), workDir);
        assertEquals(custom.toAbsolutePath(), resolved);
    }

    @Test
    @DisplayName("driver_path inexistente: error indicando la ruta probada")
    void explicitPathMissing(@TempDir Path workDir) throws IOException {
        Path missing = workDir.resolve("no-existe" + ext());
        var e = assertThrows(IllegalArgumentException.class,
            () -> DriverResolver.resolve("chrome", missing.toString(), workDir));
        assertTrue(e.getMessage().contains("no encontrado"));
        assertTrue(e.getMessage().contains(missing.toString()));
    }

    @Test
    @DisplayName("ausencia en todas partes: error listando las ubicaciones probadas")
    void notFoundAnywhere(@TempDir Path workDir) {
        var e = assertThrows(IllegalArgumentException.class,
            () -> DriverResolver.resolve("edge", null, workDir));
        String msg = e.getMessage();
        assertTrue(msg.contains("Driver de edge no encontrado"));
        assertTrue(msg.contains(workDir.resolve("driver").resolve("msedgedriver" + ext()).toString()),
            "debe listar la ubicación driver/ probada: " + msg);
        assertTrue(msg.contains("en PATH"), "debe listar la búsqueda en PATH: " + msg);
    }
}
