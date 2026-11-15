package com.example.mcp.tools;

import com.example.mcp.ExternalProcess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta pdf: conversión Office a PDF (change add-pdf-create, design D3).
 * El convertidor LibreOffice se inyecta por la seama {@code PdfTool.sofficeRunner}
 * (patrón OcrTool.ocrRunner): nunca se ejecuta el binario real en los tests
 * (sin red, build offline, sin LibreOffice requerido).
 */
class PdfToolConvertTest {

    private final PdfTool tool = new PdfTool();

    @TempDir
    Path tmp;

    /** Seama con contadores: registra los argv y el timeout de cada llamada. */
    private final AtomicInteger calls = new AtomicInteger();
    private final List<AtomicReference<List<String>>> argvs = new java.util.ArrayList<>();
    private final List<AtomicReference<Long>> timeouts = new java.util.ArrayList<>();

    @BeforeEach
    void resetSeam() {
        calls.set(0);
        argvs.clear();
        timeouts.clear();
        PdfTool.sofficeRunner = (argv, timeoutMs) -> {
            calls.incrementAndGet();
            argvs.add(new AtomicReference<>(List.copyOf(argv)));
            timeouts.add(new AtomicReference<>(timeoutMs));
            return new ExternalProcess.Result(0, "", "", false);
        };
    }

    private Path nuevoOrigen(String nombre) throws Exception {
        Path f = tmp.resolve(nombre);
        Files.writeString(f, "contenido original (falso " + nombre + ")");
        return f;
    }

    @Test
    @DisplayName("seama: por defecto delega en ExternalProcess y permite inyectar un stub")
    void seamaInyeccion() throws Exception {
        // Por defecto la seama ejecuta el binario de verdad (comando inofensivo).
        var porDefecto = PdfTool.sofficeRunner;
        ExternalProcess.Result r = porDefecto.run(List.of("git", "--version"), 5000);
        assertTrue(r.success(), "la seama por defecto debe delegar en ExternalProcess");

        // Inyección: stub del convertidor sin LibreOffice instalado.
        PdfTool.sofficeRunner =
            (argv, timeoutMs) -> new ExternalProcess.Result(0, "stub-ok", "", false);
        ExternalProcess.Result r2 =
            PdfTool.sofficeRunner.run(List.of("soffice", "--version"), 1000);
        assertEquals(0, r2.exitCode());
        assertEquals("stub-ok", r2.stdout());
        assertTrue(r2.success());
    }

    @Test
    @DisplayName("convert: extensión no aceptada (.odt) → isError listando las aceptadas")
    void convertExtensionNoAceptada() throws Exception {
        Path odt = nuevoOrigen("doc.odt");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "convert", "path", odt.toString())));
        assertTrue(e.getMessage().contains(".odt"), e.getMessage());
        assertTrue(e.getMessage().contains(".docx") && e.getMessage().contains(".xlsx")
            && e.getMessage().contains(".doc") && e.getMessage().contains(".xls"), e.getMessage());
        assertEquals(0, calls.get(), "no debe lanzarse ningún proceso");
    }

    @Test
    @DisplayName("convert: timeout_ms sobre 120000 → isError con el máximo y sin arrancar proceso")
    void convertTimeoutSobreMaximo() throws Exception {
        Path docx = nuevoOrigen("doc.docx");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "convert", "path", docx.toString(), "timeout_ms", 120_001)));
        assertTrue(e.getMessage().contains("120000"), e.getMessage());
        assertEquals(0, calls.get(), "no debe lanzarse ningún proceso (tope de seguridad)");
    }

    @Test
    @DisplayName("convert sin convertidor (seama falla el sondeo) → isError con mensaje de instalación")
    void convertSinConvertidor() throws Exception {
        Path docx = nuevoOrigen("doc.docx");
        PdfTool.sofficeRunner = (argv, timeoutMs) -> {
            throw new IOException("soffice no encontrado");
        };
        var e = assertThrows(IllegalStateException.class,
            () -> tool.execute(Map.of("action", "convert", "path", docx.toString())));
        assertTrue(e.getMessage().contains("LibreOffice"), e.getMessage());
        assertTrue(e.getMessage().contains("PATH"), e.getMessage());
    }

    @Test
    @DisplayName("convert: origen inexistente → isError")
    void convertOrigenInexistente() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "convert", "path", tmp.resolve("no-hay.docx").toString())));
        assertTrue(e.getMessage().contains("No existe el fichero"), e.getMessage());
        assertEquals(0, calls.get());
    }

    // ------------------------------------------------------------------
    // Caso feliz y destino (tareas 3.2/3.4)
    // ------------------------------------------------------------------

    /** Seama feliz: escribe un PDF en el --outdir indicado y sale 0. */
    private void seamaEscribePdfEnOutdir() {
        PdfTool.sofficeRunner = (argv, timeoutMs) -> {
            calls.incrementAndGet();
            argvs.add(new AtomicReference<>(List.copyOf(argv)));
            timeouts.add(new AtomicReference<>(timeoutMs));
            int i = argv.indexOf("--outdir");
            if (i < 0) {
                // Sondeo (--version): solo reporta la versión.
                return new ExternalProcess.Result(0, "LibreOffice 24.8.0", "", false);
            }
            try {
                Path outdir = Path.of(argv.get(i + 1));
                // PDF mínimo de una página (PDFBox).
                try (var doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
                    org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
                    doc.addPage(page);
                    doc.save(outdir.resolve("resultado.pdf").toFile());
                }
            } catch (IOException ex) {
                throw new IllegalStateException("stub: no se pudo escribir el PDF", ex);
            }
            return new ExternalProcess.Result(0, "convert to pdf ok", "", false);
        };
    }

    @Test
    @DisplayName("convert caso feliz: PDF del stub en el destino (output explícito), sin residuos")
    void convertCasoFelisOutputExplicito() throws Exception {
        seamaEscribePdfEnOutdir();
        Path docx = nuevoOrigen("informe.docx");
        Path out = tmp.resolve("out.pdf");

        String r = tool.execute(Map.of(
            "action", "convert", "path", docx.toString(), "output", out.toString()));
        assertTrue(r.contains("PDF generado"), r);
        assertTrue(r.contains("out.pdf"), r);
        assertTrue(Files.exists(out), "el destino debe existir");
        try (var doc = org.apache.pdfbox.Loader.loadPDF(out.toFile())) {
            assertEquals(1, doc.getNumberOfPages(), "el PDF del stub debe ser legible");
        }
        // El argv de la conversión (el 0 es el sondeo --version):
        // soffice --headless --convert-to pdf --outdir <dir> <origen>
        List<String> argv = argvs.get(1).get();
        assertEquals("soffice", argv.get(0));
        assertTrue(argv.contains("--headless") && argv.contains("--convert-to")
            && argv.contains("pdf") && argv.contains("--outdir"), argv.toString());
        assertEquals(docx.toString(), argv.get(argv.size() - 1), "el origen es el último argumento");
        // El outdir temporal se limpió (no quedan directorios pdf-convert-*)
        try (var stream = Files.list(tmp)) {
            assertTrue(stream.noneMatch(p ->
                p.getFileName().toString().startsWith("pdf-convert-")),
                "el outdir temporal debe limpiarse: " + tmp);
        }
    }

    @Test
    @DisplayName("convert destino por defecto: carpeta y basename del origen con .pdf")
    void convertDestinoPorDefecto() throws Exception {
        seamaEscribePdfEnOutdir();
        Path sub = tmp.resolve("docs");
        Files.createDirectories(sub);
        Path docx = sub.resolve("informe.docx");
        Files.writeString(docx, "x");

        String r = tool.execute(Map.of("action", "convert", "path", docx.toString()));
        Path esperado = sub.resolve("informe.pdf");
        assertTrue(r.contains(esperado.getFileName().toString()), r);
        assertTrue(Files.exists(esperado), "el destino por defecto debe existir: " + esperado);
    }

    @Test
    @DisplayName("convert timeout_ms por defecto 30000 (seama)")
    void convertTimeoutPorDefecto() throws Exception {
        seamaEscribePdfEnOutdir();
        Path docx = nuevoOrigen("doc.docx");
        tool.execute(Map.of("action", "convert", "path", docx.toString(),
            "output", tmp.resolve("o.pdf").toString()));
        assertEquals(30_000L, timeouts.get(1).get().longValue(),
            "la llamada de conversión usa el timeout por defecto de 30000 ms");
    }

    // ------------------------------------------------------------------
    // Fallos del convertidor (tareas 3.3/3.4)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("convert: timeout del proceso → isError indicando el timeout, sin residuo")
    void convertTimeoutDelProceso() throws Exception {
        // Stub que duerme más que el timeout indicado (200 ms) en la conversión;
        // el sondeo (--version, sin --outdir) responde bien.
        PdfTool.sofficeRunner = (argv, timeoutMs) -> {
            calls.incrementAndGet();
            if (argv.indexOf("--outdir") < 0)
                return new ExternalProcess.Result(0, "LibreOffice 24.8.0", "", false);
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            return new ExternalProcess.Result(-1, "", "", true);
        };
        Path docx = nuevoOrigen("doc.docx");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "convert", "path", docx.toString(),
                "output", tmp.resolve("o.pdf").toString(), "timeout_ms", 200)));
        assertTrue(e.getMessage().contains("Timeout de conversión"), e.getMessage());
        assertTrue(e.getMessage().contains("200 ms"), e.getMessage());
        try (var stream = Files.list(tmp)) {
            assertTrue(stream.noneMatch(p ->
                p.getFileName().toString().startsWith("pdf-convert-")),
                "el outdir temporal debe limpiarse tras el timeout: " + tmp);
        }
        assertTrue(Files.notExists(tmp.resolve("o.pdf")), "no debe crearse el destino");
    }

    @Test
    @DisplayName("convert: salida no cero → isError con el mensaje del convertidor acotado a 500")
    void convertSalidaNoCeroMensajeAcotado() throws Exception {
        String stderrLargo = "error-detalle ".repeat(100); // 1200 caracteres
        PdfTool.sofficeRunner = (argv, timeoutMs) -> {
            calls.incrementAndGet();
            if (argv.indexOf("--outdir") < 0)
                return new ExternalProcess.Result(0, "LibreOffice 24.8.0", "", false);
            return new ExternalProcess.Result(1, "", stderrLargo, false);
        };
        Path docx = nuevoOrigen("doc.docx");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "convert", "path", docx.toString(),
                "output", tmp.resolve("o.pdf").toString())));
        assertTrue(e.getMessage().contains("exit 1"), e.getMessage());
        assertTrue(e.getMessage().contains("error-detalle"), e.getMessage());
        assertTrue(e.getMessage().length() < 700,
            "el mensaje debe estar acotado (~500 chars): " + e.getMessage().length());
        assertTrue(Files.notExists(tmp.resolve("o.pdf")), "no debe crearse el destino");
    }

    @Test
    @DisplayName("convert: el tope de 120 s (spec seguridad-y-limites) se impone antes de arrancar")
    void convertTope120sSinProceso() throws Exception {
        // La seama contadora no escribe nada: si se llamara, fallaría por no PDF.
        Path docx = nuevoOrigen("doc.docx");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "convert", "path", docx.toString(), "timeout_ms", 120_001)));
        assertTrue(e.getMessage().contains("120000"), e.getMessage());
        assertEquals(0, calls.get(), "ningún proceso debe arrancar con el timeout sobre el tope");
    }
}
