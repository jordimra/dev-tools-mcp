package com.example.mcp.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Primitivas de layout de {@link PdfLayout} (change add-markdown-to-pdf, DEC-M7):
 * reflow por palabras, medición de ancho y guardado atómico.
 */
class PdfLayoutTest {

    private static final PDFont HELVETICA =
        new PDType1Font(Standard14Fonts.FontName.HELVETICA);

    @TempDir
    Path tmp;

    @Test
    @DisplayName("wrap: parte por palabras respetando los anchos medidos")
    void wrapPartePorPalabras() throws IOException {
        String text = "aa bb cc dd";
        float dosPalabras = PdfLayout.textWidth(HELVETICA, 12f, "aa bb") + 1f;
        assertEquals(List.of("aa bb", "cc dd"), PdfLayout.wrap(HELVETICA, 12f, text, dosPalabras));
    }

    @Test
    @DisplayName("wrap: un término más ancho que la línea va solo (sin partirse)")
    void wrapTerminoMasAnchoQueLaLinea() throws IOException {
        String text = "hola superlargo mundo";
        float corto = PdfLayout.textWidth(HELVETICA, 12f, "hola") + 1f;
        assertEquals(List.of("hola", "superlargo", "mundo"),
            PdfLayout.wrap(HELVETICA, 12f, text, corto));
    }

    @Test
    @DisplayName("wrap: texto vacío → una línea vacía (misma semántica que pdf create)")
    void wrapTextoVacio() throws IOException {
        assertEquals(List.of(""), PdfLayout.wrap(HELVETICA, 12f, "", 400f));
    }

    @Test
    @DisplayName("textWidth: proporcional al texto y cero para cadena vacía")
    void textWidthProporcional() throws IOException {
        float w1 = PdfLayout.textWidth(HELVETICA, 12f, "a");
        float w2 = PdfLayout.textWidth(HELVETICA, 12f, "aa");
        assertTrue(w1 > 0);
        assertEquals(w1 * 2, w2, 0.01f);
        assertEquals(0f, PdfLayout.textWidth(HELVETICA, 12f, ""), 0.001f);
    }

    private static void escribirPdf(Path f, String texto) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            try (PDPageContentStream cs = new PDPageContentStream(doc, doc.getPage(0))) {
                cs.beginText();
                cs.setFont(HELVETICA, 12f);
                cs.newLineAtOffset(72, 700);
                cs.showText(texto);
                cs.endText();
            }
            doc.save(f.toFile());
        }
    }

    @Test
    @DisplayName("saveAtomic: destino existente se reescribe y no queda residuo .mcp_tmp")
    void saveAtomicSobrescribeDestino() throws IOException {
        Path f = tmp.resolve("doc.pdf");
        escribirPdf(f, "original");
        try (PDDocument doc = new PDDocument()) {
            doc.getDocumentInformation().setTitle("nuevo");
            doc.addPage(new PDPage());
            PdfLayout.saveAtomic(doc, f);
        }
        try (PDDocument doc = Loader.loadPDF(f.toFile())) {
            assertEquals("nuevo", doc.getDocumentInformation().getTitle());
        }
        try (var stream = Files.list(tmp)) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().endsWith(".mcp_tmp")));
        }
    }

    @Test
    @DisplayName("saveAtomic: fallo (destino de solo lectura) → sin .mcp_tmp y original intacto")
    void saveAtomicFalloSinResiduo() throws IOException {
        Path f = tmp.resolve("doc.pdf");
        escribirPdf(f, "original");
        assertTrue(f.toFile().setReadOnly());
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage());
            assertThrows(IOException.class, () -> PdfLayout.saveAtomic(doc, f));
        } finally {
            f.toFile().setWritable(true); // cleanup: permite vaciar el @TempDir
        }
        assertTrue(Files.notExists(tmp.resolve("doc.pdf.mcp_tmp")),
            "debería haberse limpiado el temporal");
        try (PDDocument doc = Loader.loadPDF(f.toFile())) {
            assertEquals(1, doc.getNumberOfPages(), "el original debe seguir intacto");
        }
    }
}
