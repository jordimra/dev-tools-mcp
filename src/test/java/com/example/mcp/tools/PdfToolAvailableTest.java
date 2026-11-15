package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta pdf: acción 'available' (change add-pdf-create, design D4).
 * El sondeo de LibreOffice se inyecta por la seama {@code PdfTool.sofficeRunner}:
 * nunca se requiere el binario real (sin red, build offline).
 */
class PdfToolAvailableTest {

    @AfterEach
    void resetSeam() {
        PdfTool.sofficeRunner = (argv, timeoutMs) -> ExternalProcess.run(argv, timeoutMs, null);
    }

    @Test
    @DisplayName("available sin convertidor → isError indicando qué instalar")
    void availableSinConvertidor() {
        PdfTool.sofficeRunner =
            (argv, timeoutMs) -> { throw new java.io.IOException("soffice no encontrado"); };
        var e = assertThrows(IllegalStateException.class,
            () -> new PdfTool().execute(Map.of("action", "available")));
        assertTrue(e.getMessage().contains("LibreOffice"), e.getMessage());
        assertTrue(e.getMessage().contains("PATH"), e.getMessage());
        assertTrue(e.getMessage().contains("create"),
            "debe indicar que 'create' sigue disponible: " + e.getMessage());
    }

    @Test
    @DisplayName("available con convertidor: disponible para create y convert")
    void availableConConvertidor() {
        PdfTool.sofficeRunner = (argv, timeoutMs) ->
            new ExternalProcess.Result(0, "LibreOffice 24.8.0\n", "", false);
        String out = new PdfTool().execute(Map.of("action", "available"));
        assertTrue(out.contains("create"), out);
        assertTrue(out.contains("convert"), out);
        assertTrue(out.contains("DISPONIBLE"), out);
        assertTrue(out.contains("LibreOffice 24.8.0"), out);
    }

    @Test
    @DisplayName("available: el sondeo usa 'soffice --headless --version' con timeout de 10 s (seama)")
    void availableSondeoViaSeama() throws Exception {
        List<String> argvSeen = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicLong timeoutSeen =
            new java.util.concurrent.atomic.AtomicLong(-1);
        PdfTool.sofficeRunner = (argv, timeoutMs) -> {
            argvSeen.addAll(argv);
            timeoutSeen.set(timeoutMs);
            return new ExternalProcess.Result(0, "soffice 7.6\n", "", false);
        };
        new PdfTool().execute(Map.of("action", "available"));
        assertTrue(argvSeen.equals(List.of("soffice", "--headless", "--version")), argvSeen.toString());
        assertEquals(10_000L, timeoutSeen.get(), "timeout de sondeo");
    }
}
