package com.example.mcp.pdf;

import com.example.mcp.markdown.MarkdownBlockParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sanitización WinAnsi del renderizador Markdown → PDF: las fuentes base 14
 * no embebidas solo cubren CP1252; los code points fuera se mapean a ASCII
 * (o a '?') en vez de lanzar IllegalArgumentException de PDType1Font.encode.
 */
class MarkdownPdfRendererTest {

    @Test
    @DisplayName("map1252: símbolos no WinAnsi → equivalente ASCII; WinAnsi intacto")
    void map1252MapeaSimbolos() {
        assertEquals("A->B", MarkdownPdfRenderer.map1252("A→B"));
        assertEquals("<-A", MarkdownPdfRenderer.map1252("←A"));
        assertEquals("a<=b", MarkdownPdfRenderer.map1252("a≤b"));
        assertEquals("a>=b", MarkdownPdfRenderer.map1252("a≥b"));
        assertEquals("a!=b", MarkdownPdfRenderer.map1252("a≠b"));
        assertEquals("a~b", MarkdownPdfRenderer.map1252("a≈b"));
        assertEquals("?", MarkdownPdfRenderer.map1252("↔")); // sin entrada en tabla
        assertEquals("hola", MarkdownPdfRenderer.map1252("hola")); // sin cambios
        assertEquals("—…‘“”", MarkdownPdfRenderer.map1252("—…‘“”")); // CP1252 intacto
    }

    @Test
    @DisplayName("render: flechas en heading, párrafo y código no lanzan")
    void renderSoportaFlechas() throws IOException {
        try (PDDocument doc = new PDDocument()) {
            int pages = MarkdownPdfRenderer.render(doc,
                MarkdownBlockParser.parse(
                    "# Main → Guard\n\npárrafo con → en el medio\n\n"
                    + "```\na → b\n```\n"));
            assertTrue(pages >= 1);
        }
    }
}
