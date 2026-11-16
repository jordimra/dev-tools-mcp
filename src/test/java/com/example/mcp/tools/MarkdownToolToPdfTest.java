package com.example.mcp.tools;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Acción to_pdf de la herramienta markdown (change add-markdown-to-pdf).
 * Tarea 3.1: plomada (PDF válido, metadatos, destino, límite, guardado atómico).
 */
class MarkdownToolToPdfTest {

    private final MarkdownTool tool = new MarkdownTool();

    @TempDir
    Path tmp;

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static void escribirPdf(Path f, String titulo) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            doc.getDocumentInformation().setTitle(titulo);
            doc.addPage(new PDPage());
            doc.save(f.toFile());
        }
    }

    private static String tituloDe(Path f) throws IOException {
        try (PDDocument doc = Loader.loadPDF(f.toFile())) {
            return doc.getDocumentInformation().getTitle();
        }
    }

    private static void sinResiduoMcpTmp(Path dir) throws IOException {
        try (var stream = Files.list(dir)) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().endsWith(".mcp_tmp")));
        }
    }

    @Test
    @DisplayName("to_pdf: genera un PDF válido con title en metadatos")
    void toPdfGeneraValido() throws Exception {
        Path out = tmp.resolve("doc.pdf");
        String r = tool.execute(args(
            "action", "to_pdf", "content", "# Título\n\nHola mundo",
            "output_path", out.toString(), "title", "Mi título"));
        assertTrue(r.contains("PDF creado"), r);
        assertTrue(Files.exists(out), r);
        assertEquals("Mi título", tituloDe(out));
    }

    @Test
    @DisplayName("to_pdf: destino por defecto = carpeta y basename del origen con .pdf")
    void destinoPorDefecto() throws Exception {
        Path md = tmp.resolve("docs");
        Files.createDirectories(md);
        Path src = md.resolve("guia.md");
        Files.writeString(src, "# Guía\n\nContenido");
        String r = tool.execute(args("action", "to_pdf", "path", src.toString()));
        Path out = md.resolve("guia.pdf");
        assertTrue(Files.exists(out), r);
        assertTrue(r.contains(out.toString()), r);
    }

    @Test
    @DisplayName("to_pdf: content sin output_path → error indicando el parámetro")
    void contentSinOutputPath() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "to_pdf", "content", "Hola")));
        assertTrue(e.getMessage().contains("output_path"), e.getMessage());
    }

    @Test
    @DisplayName("to_pdf: documento > 200 000 caracteres → error indicando el tope")
    void limiteEntrada() {
        String big = "x".repeat(MarkdownTool.MAX_PDF_CHARS + 1);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(args("action", "to_pdf", "content", big,
                "output_path", tmp.resolve("big.pdf").toString())));
        assertTrue(e.getMessage().contains("200 000"), e.getMessage());
        assertFalse(Files.exists(tmp.resolve("big.pdf")));
    }

    @Test
    @DisplayName("to_pdf: destino de solo lectura → error, sin .mcp_tmp, original intacto")
    void falloGuardadoSinResiduo() throws Exception {
        Path f = tmp.resolve("doc.pdf");
        escribirPdf(f, "original");
        assertTrue(f.toFile().setReadOnly());
        try {
            RuntimeException ex = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "to_pdf", "content", "# T",
                    "output_path", f.toString())));
            assertTrue(ex.getMessage().contains("Error generando el PDF"), ex.getMessage());
        } finally {
            f.toFile().setWritable(true); // cleanup: permite vaciar el @TempDir
        }
        assertFalse(Files.exists(tmp.resolve("doc.pdf.mcp_tmp")),
            "no debe quedar temporal: " + tmp);
        assertEquals("original", tituloDe(f), "el original debe conservar su título");
    }

    @Test
    @DisplayName("to_pdf: destino existente → sobrescrito y sin residuo")
    void sobrescribeDestinoExistente() throws Exception {
        Path f = tmp.resolve("doc.pdf");
        escribirPdf(f, "original");
        String r = tool.execute(args("action", "to_pdf", "content", "# T",
            "output_path", f.toString(), "title", "nuevo"));
        assertTrue(r.contains("PDF creado"), r);
        assertEquals("nuevo", tituloDe(f), "el destino debe quedar sobrescrito");
        sinResiduoMcpTmp(tmp);
    }

    // ------------------------------------------------------------------
    // Tarea 3.2: renderizado formateado
    // ------------------------------------------------------------------

    /** Fixture sintético con todos los bloques del subconjunto (DEC-M6). */
    private static final String MD_FIXTURE = """
            # Título Principal

            Párrafo de introducción con **negrita**, *cursiva* y `codigo inline`.

            ## Sección Acentuada

            - item uno
            - item dos

            1. uno
            2. dos

            ### Subsección Extra

            | col1 | col2 |
            | ---- | ---- |
            | a    | b    |

            > una cita

            ```java
            int x = 1;
            ```
            """;

    private Path exportar(String md, String nombre) throws IOException {
        Path out = tmp.resolve(nombre);
        tool.execute(args("action", "to_pdf", "content", md, "output_path", out.toString()));
        return out;
    }

    @Test
    @DisplayName("to_pdf 3.2: texto completo extraíble (sin pérdida)")
    void textoCompletoExtraible() throws Exception {
        Path out = exportar(MD_FIXTURE, "fixture.pdf");
        String texto;
        try (PDDocument doc = Loader.loadPDF(out.toFile())) {
            // Normaliza los saltos de línea del reflow: el párrafo puede partirse
            // en varias líneas visuales dentro del PDF.
            texto = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
        for (String esperado : new String[]{
                "Título Principal",
                "Párrafo de introducción con negrita, cursiva y codigo inline.",
                "Sección Acentuada",
                "item uno", "item dos",
                "uno", "dos",
                "col1", "col2",
                "una cita",
                "int x = 1;"}) {
            assertTrue(texto.contains(esperado), "falta en la extracción: «" + esperado
                + "»\n---\n" + texto);
        }
    }

    @Test
    @DisplayName("to_pdf 3.2: la página incluye fuentes Helvetica-Bold y Courier")
    void fuentesEnRecursos() throws Exception {
        Path out = exportar(MD_FIXTURE, "fuentes.pdf");
        Set<String> fuentes = new HashSet<>();
        try (PDDocument doc = Loader.loadPDF(out.toFile())) {
            for (PDPage p : doc.getPages()) {
                for (var name : p.getResources().getFontNames()) {
                    var f = p.getResources().getFont(name);
                    if (f instanceof PDType1Font t1) fuentes.add(t1.getBaseFont());
                }
            }
        }
        assertTrue(fuentes.contains("Helvetica-Bold"), "fuentes: " + fuentes);
        assertTrue(fuentes.contains("Courier"), "fuentes: " + fuentes);
        assertTrue(fuentes.contains("Helvetica"), "fuentes: " + fuentes);
    }

    @Test
    @DisplayName("to_pdf 3.2: fixture multi-página → >1 páginas y todo el texto")
    void multipagina() throws Exception {
        StringBuilder sb = new StringBuilder("# Documento largo\n\n");
        for (int i = 0; i < 60; i++)
            sb.append("Párrafo ").append(i)
              .append(" con texto suficiente para ocupar varias líneas del documento. ".repeat(3))
              .append("\n\n");
        sb.append("## Final\n\nÚltimo párrafo de cierre.");
        Path out = exportar(sb.toString(), "largo.pdf");
        String texto;
        int pages;
        try (PDDocument doc = Loader.loadPDF(out.toFile())) {
            pages = doc.getNumberOfPages();
            texto = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
        assertTrue(pages > 1, "debería tener varias páginas: " + pages);
        assertTrue(texto.contains("Párrafo 0"), "falta el principio: " + texto.substring(0, 200));
        assertTrue(texto.contains("Párrafo 59"), "falta el penúltimo párrafo");
        assertTrue(texto.contains("Último párrafo de cierre."), "falta el final");
    }

    @Test
    @DisplayName("to_pdf 3.2: heading y cuerpo usan tamaños de fuente distintos")
    void tamañosDeFuenteDistintos() throws Exception {
        Path out = exportar(MD_FIXTURE, "tamanos.pdf");
        Set<Float> alturas = new HashSet<>();
        try (PDDocument doc = Loader.loadPDF(out.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void processTextPosition(TextPosition tp) {
                    alturas.add(Math.round(tp.getHeightDir() * 10f) / 10f);
                }
            };
            stripper.getText(doc);
        }
        float max = 0f, min = Float.MAX_VALUE;
        for (float a : alturas) {
            if (a > max) max = a;
            if (a < min) min = a;
        }
        assertTrue(alturas.size() >= 3, "tamaños distintos esperados (≥3): " + alturas);
        assertTrue(max - min > 5f, "el heading (18 pt) y el cuerpo (11 pt) deben diferir: " + alturas);
    }
}
