package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta pdf: acción 'create' (change add-pdf-create, design D2).
 * Fixtures sintéticos en @TempDir; el PDF se verifica con las propias acciones
 * de lectura de la tool (dogfooding) y con PDFBox.
 */
class PdfToolCreateTest {

    private final PdfTool tool = new PdfTool();

    @TempDir
    Path tmp;

    private static List<Map<String, Object>> sections(Map<String, Object>... secs) {
        return List.of(secs);
    }

    @Test
    @DisplayName("create con título y dos secciones: PDF válido, título en metadatos y texto en orden")
    void createTituloYSecciones() throws Exception {
        Path out = tmp.resolve("doc.pdf");
        String r = tool.execute(Map.of(
            "action", "create",
            "output_path", out.toString(),
            "title", "Informe de prueba",
            "sections", sections(
                Map.of("heading", "Introducción", "lines", List.of("linea uno", "linea dos")),
                Map.of("lines", List.of("cuerpo final")))));
        assertTrue(r.contains("PDF creado"), r);
        assertTrue(r.contains("doc.pdf"), r);

        // Metadatos y texto extraíbles con la propia tool
        String info = tool.execute(Map.of("action", "info", "path", out.toString()));
        assertTrue(info.contains("Título:      Informe de prueba"), info);

        String text = tool.execute(Map.of("action", "extract_text", "path", out.toString()));
        int iTitulo = text.indexOf("Informe de prueba");
        int iHeading = text.indexOf("Introducción");
        int iUno = text.indexOf("linea uno");
        int iDos = text.indexOf("linea dos");
        int iCuerpo = text.indexOf("cuerpo final");
        assertTrue(iTitulo >= 0 && iTitulo < iHeading, "título antes que el heading: " + text);
        assertTrue(iHeading < iUno && iUno < iDos && iDos < iCuerpo,
            "texto en orden: " + text);
    }

    @Test
    @DisplayName("create: texto largo → 2+ páginas con todo el texto conservado (reflow por palabras)")
    void createPaginacionTextoLargo() throws Exception {
        Path out = tmp.resolve("largo.pdf");
        List<String> lines = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++)
            lines.add("Linea numero " + i + " con texto suficiente para ocupar la mayoria "
                + "de la pagina A4 en cuerpo 11 puntos");
        // Un término más ancho que la línea: se conserva íntegro (sin partirse).
        lines.add("TerminoLargo".repeat(30));

        String r = tool.execute(Map.of(
            "action", "create", "output_path", out.toString(),
            "sections", sections(Map.of("lines", lines))));
        try (var doc = org.apache.pdfbox.Loader.loadPDF(out.toFile())) {
            assertTrue(doc.getNumberOfPages() >= 2, "páginas: " + doc.getNumberOfPages());
        }
        assertTrue(r.contains("página(s)"), r);

        String text = tool.execute(Map.of("action", "extract_text", "path", out.toString()));
        for (int i : new int[] { 0, 30, 59 })
            assertTrue(text.contains("Linea numero " + i + " "), "falta la línea " + i + ": " + text.length());
        assertTrue(text.contains("TerminoLargo".repeat(3)), "falta el término largo");
    }

    @Test
    @DisplayName("reflow: wrapLine parte por palabras y respeta los anchos medidos")
    void wrapLinePorPalabras() throws Exception {
        var font = new org.apache.pdfbox.pdmodel.font.PDType1Font(
            org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA);
        float width = PdfTool.fontWidthPt(font, PdfTool.BODY_SIZE,
            "palabra una palabra dos palabra");
        // width = ancho exacto de las 5 primeras palabras: la primera línea es
        // justo ese trozo y el resto cae a la segunda línea.
        var wrapped = PdfTool.wrapLine(font, PdfTool.BODY_SIZE,
            "palabra una palabra dos palabra tres cuatro cinco", width);
        assertEquals(List.of("palabra una palabra dos palabra", "tres cuatro cinco"), wrapped);
    }

    @Test
    @DisplayName("create sin sections → isError indicando el argumento")
    void createSinSections() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "create", "output_path", tmp.resolve("x.pdf").toString())));
        assertTrue(e.getMessage().contains("'sections'"), e.getMessage());
    }

    @Test
    @DisplayName("create con sections vacío → isError")
    void createSectionsVacio() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "create", "output_path", tmp.resolve("x.pdf").toString(),
                "sections", List.of())));
        assertTrue(e.getMessage().contains("'sections'"), e.getMessage());
    }

    @Test
    @DisplayName("create con una sección sin lines → isError")
    void createSeccionSinLines() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "create", "output_path", tmp.resolve("x.pdf").toString(),
                "sections", sections(Map.of("heading", "solo heading")))));
        assertTrue(e.getMessage().contains("'lines'"), e.getMessage());
    }

    @Test
    @DisplayName("create con sección de líneas vacías → isError")
    void createSeccionLineasVacias() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "create", "output_path", tmp.resolve("x.pdf").toString(),
                "sections", sections(Map.of("lines", List.of("   ", ""))))));
        assertTrue(e.getMessage().contains("'lines'"), e.getMessage());
    }

    @Test
    @DisplayName("create con entrada sobre 200 000 caracteres → isError indicando el límite")
    void createEntradaDemasiadoGrande() {
        String grande = "x".repeat(200_001);
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "create", "output_path", tmp.resolve("x.pdf").toString(),
                "sections", sections(Map.of("lines", List.of(grande))))));
        assertTrue(e.getMessage().contains("200000"), e.getMessage());
    }

    @Test
    @DisplayName("create sin output_path → isError por argumento faltante")
    void createSinOutputPath() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "create",
                "sections", sections(Map.of("lines", List.of("hola"))))));
        assertTrue(e.getMessage().contains("'output_path'"), e.getMessage());
    }
}
