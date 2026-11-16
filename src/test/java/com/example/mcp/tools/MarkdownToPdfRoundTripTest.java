package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integración round-trip entre herramientas: {@code markdown to_pdf} →
 * {@code pdf extract_text} (change add-markdown-to-pdf, tarea 4.1).
 * El texto del documento debe recuperarse completo en la extracción.
 */
class MarkdownToPdfRoundTripTest {

    private final MarkdownTool markdown = new MarkdownTool();
    private final PdfTool pdf = new PdfTool();

    @TempDir
    Path tmp;

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    @DisplayName("round-trip: el texto MD se recupera completo vía pdf extract_text")
    void roundTrip() throws IOException {
        Path md = tmp.resolve("guia.md");
        String contenido = """
                # Guía de prueba

                Contenido con **negrita** y una lista:

                - alpha
                - beta

                ## Sección final

                Cierre del documento.
                """;
        Files.writeString(md, contenido);

        String out = markdown.execute(args("action", "to_pdf", "path", md.toString()));
        Path pdfFile = tmp.resolve("guia.pdf");
        assertTrue(Files.exists(pdfFile), out);
        assertTrue(out.contains("PDF creado"), out);

        String texto = pdf.execute(args("action", "extract_text", "path", pdfFile.toString()));
        // Normaliza los saltos de línea del reflow del PDF.
        String normalizado = texto.replaceAll("\\s+", " ");
        for (String esperado : new String[]{
                "Guía de prueba",
                "Contenido con negrita y una lista:",
                "alpha",
                "beta",
                "Sección final",
                "Cierre del documento."}) {
            assertTrue(normalizado.contains(esperado),
                "falta en la extracción: «" + esperado + "»\n---\n" + texto);
        }
    }
}
