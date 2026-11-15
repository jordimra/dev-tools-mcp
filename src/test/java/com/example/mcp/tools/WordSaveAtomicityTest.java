package com.example.mcp.tools;

import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regresión D2 (change fix-excel-word-tmp-cleanup): si el reemplazo atómico
 * falla, la operación no debe dejar residuo {@code .mcp_tmp} y el documento
 * original debe seguir intacto (atomo: todo o nada).
 *
 * <p>Estrategia (Windows-first): destino con {@code setReadOnly(true)} →
 * {@code Files.move} con {@code REPLACE_EXISTING} lanza
 * {@code AccessDeniedException}, y la herramienta propaga la excepción
 * (el adaptador la convierte en {@code isError}).
 */
class WordSaveAtomicityTest {

    private final WordTool tool = new WordTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("replace_text sobre .docx de solo lectura: excepción, sin .mcp_tmp y original intacto")
    void replaceTextReadOnlyDestLeavesNoTmpAndKeepsOriginal() throws Exception {
        File f = tmp.resolve("doc.docx").toFile();

        // Documento .docx válido con contenido previo conocido (POI)
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("texto-original");
            try (OutputStream os = Files.newOutputStream(f.toPath())) {
                doc.write(os);
            }
        }

        // Destino de solo lectura: el reemplazo (Files.move REPLACE_EXISTING) debe fallar
        assertTrue(f.setReadOnly(), "no se pudo marcar el fichero como de solo lectura");

        RuntimeException ex = null;
        try {
            tool.execute(Map.of("action", "replace_text", "path", f.toString(),
                                "old_text", "texto-original", "new_text", "texto-nuevo"));
            // No debe llegar aquí: el move debe fallar y propagar la excepción (isError)
            throw new AssertionError("Se esperaba excepción al guardar sobre un fichero de solo lectura");
        } catch (RuntimeException e) {
            ex = e;
        } finally {
            // Cleanup: restaura la escribibilidad (permite vaciar el @TempDir)
            f.setWritable(true);
        }

        // (a) Se lanzó la excepción (el adaptador la convierte en isError)
        assertNotNull(ex, "debería haberse propagado la excepción del guardado fallido");

        // (b) No queda residuo <nombre>.docx.mcp_tmp en el directorio
        Path tmpFile = tmp.resolve("doc.docx.mcp_tmp");
        assertTrue(Files.notExists(tmpFile), "debería haberse limpiado el temporal: " + tmpFile);
        try (var stream = Files.list(tmp)) {
            assertTrue(stream.noneMatch(p -> p.getFileName().toString().endsWith(".mcp_tmp")),
                       "no debe quedar ningún .mcp_tmp en " + tmp);
        }

        // (c) El original sigue legible con su contenido previo (el reemplazo no aplicó)
        try (InputStream is = Files.newInputStream(f.toPath());
             XWPFDocument doc = new XWPFDocument(is);
             XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
            String text = extractor.getText();
            assertTrue(text.contains("texto-original"), "el original debe conservar su texto: " + text);
            assertTrue(!text.contains("texto-nuevo"), "el reemplazo no debe haber aplicado: " + text);
        }
    }
}