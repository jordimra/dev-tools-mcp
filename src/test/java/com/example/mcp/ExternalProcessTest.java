package com.example.mcp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Helper ExternalProcess (design D2): argv por lista, timeout, stdout/stderr
 * separados, UTF-8 explícito. Solo Windows (entorno objetivo, config).
 */
@EnabledOnOs(OS.WINDOWS)
class ExternalProcessTest {

    @Test
    @DisplayName("cmd /c echo: captura stdout y exit code 0")
    void echoCapturesStdout() throws IOException {
        var r = ExternalProcess.run(List.of("cmd", "/c", "echo", "hola"), 10_000, null);
        assertTrue(r.success(), r.errorMessage());
        assertEquals(0, r.exitCode());
        assertTrue(r.stdout().contains("hola"), r.stdout());
        assertTrue(r.stderr().isBlank(), r.stderr());
    }

    @Test
    @DisplayName("stdout y stderr capturados por separado (java -version escribe en stderr)")
    void stderrSeparate() throws IOException {
        var r = ExternalProcess.run(List.of("java", "-version"), 10_000, null);
        assertTrue(r.stderr().contains("openjdk version"), "stderr: " + r.stderr());
        assertTrue(r.stdout().isBlank(), "stdout: " + r.stdout());
    }

    @Test
    @DisplayName("Timeout: ping -n 5 (≈4 s) se fuerza a morir a los 1 s")
    void timeoutKillsProcess() throws IOException {
        long t0 = System.nanoTime();
        var r = ExternalProcess.run(List.of("ping", "-n", "5", "127.0.0.1"), 1_000, null);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(r.timedOut(), r.errorMessage());
        assertTrue(ms < 4_000, "debe terminar antes de que ping acabe (" + ms + " ms)");
    }

    @Test
    @DisplayName("Binario inexistente → IOException (la herramienta convertirá en isError)")
    void missingBinary() {
        assertThrows(IOException.class,
            () -> ExternalProcess.run(List.of("este-binario-no-existe-xyz"), 5_000, null));
    }

    @Test
    @DisplayName("stdin del hijo en EOF inmediato: un lector de stdin no cuelga (regresión soffice)")
    void childStdinIsImmediateEof() throws IOException {
        // powershell lee una línea de stdin: con entrada nula ReadLine() devuelve
        // null al instante; con un pipe abierto (comportamiento anterior) colgaría
        // hasta el timeout.
        long t0 = System.nanoTime();
        var r = ExternalProcess.run(List.of("powershell", "-NoProfile", "-Command",
            "$s=[Console]::In.ReadLine(); 'fin ' + ($s -eq $null)"), 15_000, null);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(r.success(), r.errorMessage());
        assertTrue(r.stdout().contains("fin True"), "stdout: " + r.stdout());
        assertTrue(ms < 10_000, "no debe esperar al stdin (" + ms + " ms)");
    }
}
