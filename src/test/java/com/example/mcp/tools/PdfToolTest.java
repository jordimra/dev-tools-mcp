package com.example.mcp.tools;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta pdf (spec pdf). Tests de caracterización con fixtures PDF
 * sintéticos generados con PDFBox en @TempDir (DEC-6). La herramienta es de
 * lectura por defecto: la escritura queda restringida a create/convert
 * (requirement «Solo lectura» modificado por add-pdf-create); los tests de
 * esas acciones viven en PdfToolCreateTest/PdfToolConvertTest/PdfToolAvailableTest.
 */
class PdfToolTest {

    private final PdfTool tool = new PdfTool();

    @TempDir
    Path tmp;

    /** Crea un PDF sintético de 2 páginas con texto por página y metadatos. */
    private Path crearPdf() throws IOException {
        Path f = tmp.resolve("doc.pdf");
        try (PDDocument doc = new PDDocument()) {
            String[] paginas = {"pagina uno texto", "pagina dos texto"};
            for (String t : paginas) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(72, 700);
                    cs.showText(t);
                    cs.endText();
                }
            }
            PDDocumentInformation info = new PDDocumentInformation();
            info.setTitle("Mi PDF");
            info.setAuthor("Autor Test");
            doc.setDocumentInformation(info);
            doc.save(f.toFile());
        }
        return f;
    }

    @Test
    @DisplayName("extract_text: texto completo de ambas páginas")
    void extractTexto() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "extract_text", "path", f.toString()));
        assertTrue(out.contains("Páginas extraídas: 1\u20132 de 2"), out);
        assertTrue(out.contains("pagina uno texto"), out);
        assertTrue(out.contains("pagina dos texto"), out);
    }

    @Test
    @DisplayName("extract_text: rango page_from=2 → solo la segunda página")
    void extractTextoRango() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "extract_text", "path", f.toString(), "page_from", 2));
        assertTrue(out.contains("Páginas extraídas: 2\u20132 de 2"), out);
        assertTrue(out.contains("pagina dos texto"), out);
        assertFalse(out.contains("pagina uno texto"), out);
    }

    @Test
    @DisplayName("extract_page: página concreta 1-based")
    void extractPage() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "extract_page", "path", f.toString(), "page", 1));
        assertTrue(out.contains("Página 1 de 2"), out);
        assertTrue(out.contains("pagina uno texto"), out);
    }

    @Test
    @DisplayName("extract_page: página fuera de rango → IllegalArgumentException")
    void extractPageFueraDeRango() throws IOException {
        Path f = crearPdf();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("action", "extract_page", "path", f.toString(), "page", 99)));
        assertTrue(e.getMessage().contains("no existe"), e.getMessage());
    }

    @Test
    @DisplayName("extract_page: falta 'page' → IllegalArgumentException")
    void extractPageFaltaParametro() throws IOException {
        Path f = crearPdf();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("action", "extract_page", "path", f.toString())));
        assertTrue(e.getMessage().contains("Falta el parámetro 'page'"), e.getMessage());
    }

    @Test
    @DisplayName("info: páginas, cifrado y metadatos")
    void info() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "info", "path", f.toString()));
        assertTrue(out.contains("Páginas:     2"), out);
        assertTrue(out.contains("Cifrado:     no"), out);
        assertTrue(out.contains("Título:      Mi PDF"), out);
        assertTrue(out.contains("Autor:       Autor Test"), out);
    }

    @Test
    @DisplayName("list_pages: cada página con preview de texto")
    void listPages() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "list_pages", "path", f.toString()));
        assertTrue(out.contains("2 páginas"), out);
        assertTrue(out.contains("p.  1"), out);
        assertTrue(out.contains("p.  2"), out);
        assertTrue(out.contains("pagina uno texto"), out);
    }

    @Test
    @DisplayName("search: coincidencia literal con página y línea")
    void searchLiteral() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "search", "path", f.toString(), "pattern", "pagina dos"));
        assertTrue(out.contains("1 coincidencia(s)"), out);
        assertTrue(out.contains("p.2:1"), out);
    }

    @Test
    @DisplayName("search: regex habilitada (2 páginas coinciden)")
    void searchRegex() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "search", "path", f.toString(),
                "pattern", "pagina (uno|dos)", "regex", true));
        assertTrue(out.contains("2 coincidencia(s)"), out);
    }

    @Test
    @DisplayName("search: sin coincidencias → mensaje")
    void searchSinCoincidencias() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "search", "path", f.toString(), "pattern", "zzz"));
        assertTrue(out.contains("Sin coincidencias para «zzz»"), out);
    }

    @Test
    @DisplayName("solo lectura: acciones de generación declaradas y sin edición de PDF existente")
    void soloLectura() {
        @SuppressWarnings("unchecked")
        Map<String, Object> props = (Map<String, Object>) tool.inputSchema().get("properties");
        @SuppressWarnings("unchecked")
        Map<String, Object> action = (Map<String, Object>) props.get("action");
        @SuppressWarnings("unchecked")
        List<String> enum_ = (List<String>) action.get("enum");
        // Requirement «Solo lectura» MODIFICADO (change add-pdf-create, DEC-P1):
        // las únicas acciones de escritura son create/convert (y available);
        // ninguna modifica un PDF existente.
        assertTrue(enum_.contains("extract_text"), enum_.toString());
        assertTrue(enum_.contains("search"), enum_.toString());
        assertTrue(enum_.contains("create"), enum_.toString());
        assertTrue(enum_.contains("convert"), enum_.toString());
        assertTrue(enum_.contains("available"), enum_.toString());
        assertFalse(enum_.contains("write"), "no debe existir acción de escritura: " + enum_);
        assertFalse(enum_.contains("append"), enum_.toString());
        assertFalse(enum_.contains("replace"), "sin edición de PDF existente: " + enum_);
        assertFalse(enum_.contains("edit"), enum_.toString());
    }

    @Test
    @DisplayName("compare: mismo texto → RESULTADO IDENTICO")
    void compareIdentico() throws IOException {
        Path f = crearPdf();
        String out = tool.execute(Map.of("action", "compare", "path", f.toString(), "path_b", f.toString()));
        assertTrue(out.contains("RESULTADO: texto IDENTICO"), out);
    }

    @Test
    @DisplayName("errores: fichero inexistente → RuntimeException")
    void errorNoExiste() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(Map.of("action", "extract_text", "path", tmp.resolve("no_hay.pdf").toString())));
        assertTrue(e.getMessage().contains("No existe el fichero"), e.getMessage());
    }

    @Test
    @DisplayName("errores: no es un PDF → RuntimeException de lectura")
    void errorNoEsPdf() throws IOException {
        Path f = tmp.resolve("falso.pdf");
        Files.writeString(f, "esto no es un PDF");
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(Map.of("action", "extract_text", "path", f.toString())));
        assertTrue(e.getMessage().contains("Error leyendo PDF"), e.getMessage());
    }
}