package com.example.mcp.tools;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regresión D2 (change fix-excel-word-tmp-cleanup): si el reemplazo atómico
 * falla, la operación no debe dejar residuo {@code .mcp_tmp} y el original
 * debe seguir intacto (atomo: todo o nada).
 *
 * <p>Estrategia (Windows-first): destino con {@code setReadOnly(true)} →
 * {@code Files.move} con {@code REPLACE_EXISTING} lanza
 * {@code AccessDeniedException}, y la herramienta propaga la excepción
 * (el adaptador la convierte en {@code isError}).
 */
class ExcelSaveAtomicityTest {

    private final ExcelTool tool = new ExcelTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("write_cell sobre fichero de solo lectura: excepción, sin .mcp_tmp y original intacto")
    void writeCellReadOnlyDestLeavesNoTmpAndKeepsOriginal() throws Exception {
        File f = tmp.resolve("libro.xlsx").toFile();

        // Fichero .xlsx válido con contenido previo conocido (POI)
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("Hoja1");
            Row row = sheet.createRow(0);
            row.createCell(0).setCellValue("contenido-original");
            try (OutputStream os = Files.newOutputStream(f.toPath())) {
                wb.write(os);
            }
        }

        // Destino de solo lectura: el reemplazo (Files.move REPLACE_EXISTING) debe fallar
        assertTrue(f.setReadOnly(), "no se pudo marcar el fichero como de solo lectura");

        RuntimeException ex = null;
        try {
            tool.execute(Map.of("action", "write_cell", "path", f.toString(),
                                "cell", "B2", "value", "nuevo-valor"));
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

        // (b) No queda residuo <nombre>.xlsx.mcp_tmp en el directorio
        Path tmpFile = tmp.resolve("libro.xlsx.mcp_tmp");
        assertTrue(Files.notExists(tmpFile), "debería haberse limpiado el temporal: " + tmpFile);
        try (var stream = Files.list(tmp)) {
            assertTrue(stream.noneMatch(p -> p.getFileName().toString().endsWith(".mcp_tmp")),
                       "no debe quedar ningún .mcp_tmp en " + tmp);
        }

        // (c) El original sigue legible con su contenido previo (la escritura no aplicó)
        try (InputStream is = Files.newInputStream(f.toPath());
             Workbook wb = new XSSFWorkbook(is)) {
            Sheet sheet = wb.getSheet("Hoja1");
            assertNotNull(sheet, "la hoja original debe seguir existiendo");
            Row row0 = sheet.getRow(0);
            assertNotNull(row0);
            assertEquals("contenido-original", row0.getCell(0).getStringCellValue());
            assertNull(sheet.getRow(1), "la fila B2 no debe haberse escrito en el original");
        }
    }
}