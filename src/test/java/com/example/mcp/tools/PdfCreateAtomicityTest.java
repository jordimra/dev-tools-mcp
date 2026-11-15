package com.example.mcp.tools;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guardado atómico de 'create' (change add-pdf-create, design D5; patrón
 * WordSaveAtomicityTest): si el reemplazo falla, sin residuo {@code .mcp_tmp}
 * y el destino original intacto; destino existente se sobrescribe.
 */
class PdfCreateAtomicityTest {

    private final PdfTool tool = new PdfTool();

    @TempDir
    Path tmp;

    private static void escribirPdf(Path f, String titulo) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            doc.getDocumentInformation().setTitle(titulo);
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                    org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(72, 700);
                cs.showText("contenido previo");
                cs.endText();
            }
            doc.save(f.toFile());
        }
    }

    private static String tituloDe(Path f) throws Exception {
        try (PDDocument doc = Loader.loadPDF(f.toFile())) {
            return doc.getDocumentInformation().getTitle();
        }
    }

    private Map<String, Object> createArgs(Path out) {
        return Map.of(
            "action", "create",
            "output_path", out.toString(),
            "title", "nuevo titulo",
            "sections", List.of(Map.of("lines", List.of("nueva linea"))));
    }

    @Test
    @DisplayName("create sobre destino de solo lectura: excepción, sin .mcp_tmp y original intacto")
    void createReadOnlyDestLeavesNoTmpAndKeepsOriginal() throws Exception {
        File f = tmp.resolve("doc.pdf").toFile();
        escribirPdf(f.toPath(), "titulo original");
        assertTrue(f.setReadOnly(), "no se pudo marcar el fichero como de solo lectura");

        RuntimeException ex = null;
        try {
            tool.execute(createArgs(f.toPath()));
            throw new AssertionError("Se esperaba excepción al guardar sobre un fichero de solo lectura");
        } catch (RuntimeException e) {
            ex = e;
        } finally {
            f.setWritable(true); // cleanup: permite vaciar el @TempDir
        }

        assertNotNull(ex, "debería haberse propagado la excepción del guardado fallido");
        Path tmpFile = tmp.resolve("doc.pdf.mcp_tmp");
        assertTrue(Files.notExists(tmpFile), "debería haberse limpiado el temporal: " + tmpFile);
        try (var stream = Files.list(tmp)) {
            assertTrue(stream.noneMatch(p -> p.getFileName().toString().endsWith(".mcp_tmp")),
                "no debe quedar ningún .mcp_tmp en " + tmp);
        }
        assertEquals("titulo original", tituloDe(f.toPath()),
            "el original debe conservar su título (el guardado no aplicó)");
    }

    @Test
    @DisplayName("create sobre destino existente: sobrescribe (REPLACE_EXISTING) y sin residuo")
    void createSobrescribeDestinoExistente() throws Exception {
        Path f = tmp.resolve("doc.pdf");
        escribirPdf(f, "titulo original");

        String out = tool.execute(createArgs(f));
        assertTrue(out.contains("PDF creado"), out);
        assertEquals("nuevo titulo", tituloDe(f), "el destino debe quedar sobrescrito");
        try (var stream = Files.list(tmp)) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().endsWith(".mcp_tmp")),
                "no debe quedar residuo .mcp_tmp: " + tmp);
        }
    }
}
