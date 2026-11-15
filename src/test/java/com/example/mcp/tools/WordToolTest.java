package com.example.mcp.tools;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta word (spec word). Tests de caracterización con fixtures .docx
 * sintéticos en @TempDir (la herramienta misma y POI directo). El soporte .doc
 * real queda fuera de automatización (DEC-6): solo se cubren los rechazos
 * documentados y el error de lectura de un .doc no válido.
 */
class WordToolTest {

    private final WordTool tool = new WordTool();

    @TempDir
    Path tmp;

    /** Crea un .docx con título y dos párrafos usando el propio tool. */
    private Path crearDocx() {
        Path f = tmp.resolve("doc.docx");
        tool.execute(Map.of("action", "create", "path", f.toString(),
                "title", "Doc Título",
                "paragraphs", List.of("Párrafo uno con Mundo", "Segundo párrafo")));
        return f;
    }

    @Test
    @DisplayName("create: .docx con título y párrafos; fichero escrito")
    void createDocx() {
        Path f = tmp.resolve("nuevo.docx");
        String out = tool.execute(Map.of("action", "create", "path", f.toString(),
                "title", "Mi Informe", "paragraphs", List.of("Uno", "Dos", "Tres")));
        assertTrue(out.contains("Creado"), out);
        assertTrue(out.contains("título: «Mi Informe»"), out);
        assertTrue(out.contains("3 párrafo(s)"), out);
        assertTrue(Files.exists(f));
    }

    @Test
    @DisplayName("create: fichero existente sin overwrite → error; con overwrite sí")
    void createExistente() {
        Path f = crearDocx();
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(Map.of("action", "create", "path", f.toString(),
                        "paragraphs", List.of("x"))));
        assertTrue(e.getMessage().contains("El fichero ya existe"), e.getMessage());

        String out = tool.execute(Map.of("action", "create", "path", f.toString(),
                "paragraphs", List.of("nuevo contenido"), "overwrite", true));
        assertTrue(out.contains("Creado"), out);
    }

    @Test
    @DisplayName("create .doc → UnsupportedOperationException (DEC-6: solo .docx)")
    void createDocNoSoportado() {
        UnsupportedOperationException e = assertThrows(UnsupportedOperationException.class,
                () -> tool.execute(Map.of("action", "create", "path", tmp.resolve("d.doc").toString(),
                        "paragraphs", List.of("x"))));
        assertTrue(e.getMessage().contains("solo está soportada para .docx"), e.getMessage());
    }

    @Test
    @DisplayName("extract_text: título y párrafos del documento")
    void extractText() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "extract_text", "path", f.toString()));
        assertTrue(out.contains("Documento: " + f.getFileName().toString()), out);
        assertTrue(out.contains("Doc Título"), out);
        assertTrue(out.contains("Párrafo uno con Mundo"), out);
        assertTrue(out.contains("Segundo párrafo"), out);
    }

    @Test
    @DisplayName("info: formato OOXML, título y nº de párrafos")
    void info() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "info", "path", f.toString()));
        assertTrue(out.contains("Formato:    .docx (OOXML)"), out);
        assertTrue(out.contains("Título:     Doc Título"), out);
        assertTrue(out.contains("Párrafos:   3"), "título + 2 párrafos: " + out);
    }

    @Test
    @DisplayName("list_sections: estilos y textos (Heading1 + Normal)")
    void listSections() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "list_sections", "path", f.toString()));
        assertTrue(out.contains("Doc Título"), out);
        assertTrue(out.contains("Heading1"), out);
        assertTrue(out.contains("Párrafo uno con Mundo"), out);
        assertTrue(out.contains("Normal"), out);
    }

    @Test
    @DisplayName("read_tables: documento sin tablas → mensaje")
    void readTablesVacio() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "read_tables", "path", f.toString()));
        assertTrue(out.contains("El documento no contiene tablas."), out);
    }

    @Test
    @DisplayName("read_tables: tabla 2×2 creada con POI → valores y cabecera")
    void readTables() throws IOException {
        Path f = tmp.resolve("tablas.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFTable t = doc.createTable(2, 2);
            t.getRow(0).getCell(0).setText("h1");
            t.getRow(0).getCell(1).setText("h2");
            t.getRow(1).getCell(0).setText("v1");
            t.getRow(1).getCell(1).setText("v2");
            doc.write(Files.newOutputStream(f));
        }
        String out = tool.execute(Map.of("action", "read_tables", "path", f.toString()));
        assertTrue(out.contains("1 tabla(s)"), out);
        assertTrue(out.contains("=== Tabla 1 ==="), out);
        assertTrue(out.contains("h1"), out);
        assertTrue(out.contains("v2"), out);
    }

    @Test
    @DisplayName("search: case-insensitive («mundo» encuentra «Mundo»)")
    void searchCaseInsensitive() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "search", "path", f.toString(), "pattern", "mundo"));
        assertTrue(out.contains("1 coincidencia(s)"), out);
        assertTrue(out.contains("Párrafo uno con Mundo"), out);
    }

    @Test
    @DisplayName("search: regex habilitada")
    void searchRegex() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "search", "path", f.toString(),
                "pattern", "párrafo [uo]no", "regex", true));
        assertTrue(out.contains("1 coincidencia(s)"), out);
    }

    @Test
    @DisplayName("search: sin coincidencias → mensaje")
    void searchSinCoincidencias() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "search", "path", f.toString(), "pattern", "zzz"));
        assertTrue(out.contains("Sin coincidencias para «zzz»"), out);
    }

    @Test
    @DisplayName("replace_text: reemplaza todas las ocurrencias y guarda (conteo)")
    void replaceText() {
        Path f = tmp.resolve("rep.docx");
        tool.execute(Map.of("action", "create", "path", f.toString(), "paragraphs", List.of("hola hola")));
        String out = tool.execute(Map.of("action", "replace_text", "path", f.toString(),
                "old_text", "hola", "new_text", "adiós"));
        assertTrue(out.contains("Realizadas 2 sustitución(es) de «hola» → «adiós»"), out);
        String txt = tool.execute(Map.of("action", "extract_text", "path", f.toString()));
        assertTrue(txt.contains("adiós adiós"), txt);
        assertFalse(txt.contains("hola"), txt);
    }

    @Test
    @DisplayName("replace_text: sin ocurrencias → mensaje y sin cambios")
    void replaceTextSinCambios() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "replace_text", "path", f.toString(),
                "old_text", "noexiste", "new_text", "nada"));
        assertTrue(out.contains("No se encontró «noexiste»"), out);
        assertTrue(out.contains("Sin cambios."), out);
    }

    @Test
    @DisplayName("Q-05: replace_text aplasta runs (línea base): párrafo multi-run → run único")
    void q05AplastadoDeRuns() throws IOException {
        Path f = tmp.resolve("runs.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            XWPFRun r1 = p.createRun();
            r1.setText("hola ");
            r1.setBold(true);
            XWPFRun r2 = p.createRun();
            r2.setText("hola");
            doc.write(Files.newOutputStream(f));
        }
        String out = tool.execute(Map.of("action", "replace_text", "path", f.toString(),
                "old_text", "hola", "new_text", "adiós"));
        assertTrue(out.contains("Realizadas 2 sustitución(es)"), out);

        try (XWPFDocument doc = new XWPFDocument(Files.newInputStream(f))) {
            XWPFParagraph p = doc.getParagraphs().stream()
                    .filter(x -> "adiós adiós".equals(x.getText()))
                    .findFirst().orElse(null);
            assertNotNull(p, "párrafo reemplazado debe existir");
            assertEquals(1, p.getRuns().size(), "Q-05: los runs se aplastan en uno solo");
            assertTrue(p.getRuns().get(0).isBold(), "se conserva el estilo del primer run");
        }
    }

    @Test
    @DisplayName("append_text: añade párrafos al final y guarda")
    void appendText() {
        Path f = crearDocx();
        String out = tool.execute(Map.of("action", "append_text", "path", f.toString(),
                "paragraphs", List.of("Tercero", "Cuarto")));
        assertTrue(out.contains("Añadidos 2 párrafo(s)"), out);
        String txt = tool.execute(Map.of("action", "extract_text", "path", f.toString()));
        assertTrue(txt.contains("Tercero"), txt);
        assertTrue(txt.contains("Cuarto"), txt);
    }

    @Test
    @DisplayName(".doc: replace_text/append_text rechazados (solo lectura, DEC-6)")
    void docRechazaEscritura() throws IOException {
        Path f = tmp.resolve("dummy.doc");
        Files.writeString(f, "esto no es un .doc real (DEC-6)");
        UnsupportedOperationException e1 = assertThrows(UnsupportedOperationException.class,
                () -> tool.execute(Map.of("action", "replace_text", "path", f.toString(),
                        "old_text", "a", "new_text", "b")));
        assertTrue(e1.getMessage().contains("solo están soportadas para .docx"), e1.getMessage());
        UnsupportedOperationException e2 = assertThrows(UnsupportedOperationException.class,
                () -> tool.execute(Map.of("action", "append_text", "path", f.toString(),
                        "paragraphs", List.of("x"))));
        assertTrue(e2.getMessage().contains("solo están soportadas para .docx"), e2.getMessage());
    }

    @Test
    @DisplayName(".doc inválido: extract_text → IllegalArgumentException «UNKNOWN file» (POI, línea base)")
    void docLecturaError() throws IOException {
        // Desviación documentada (D1): POI 5.3 lanza IllegalArgumentException
        // (no IOException) para un .doc que no es OLE2 y el tool no la envuelve.
        // Además, el FileInputStream de esa ruta de error queda abierto hasta GC
        // (fuga observada); se libera el handle antes de que JUnit limpie @TempDir.
        Path f = tmp.resolve("roto.doc");
        Files.writeString(f, "bytes aleatorios que no son HWPF");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("action", "extract_text", "path", f.toString())));
        assertTrue(e.getMessage().contains("UNKNOWN file"), e.getMessage());
        liberarHandleFugado(f);
    }

    /** Suelta el handle fugado por la ruta de error de HWPFDocument antes de la limpieza de @TempDir. */
    private static void liberarHandleFugado(Path f) throws IOException {
        for (int i = 0; i < 20 && Files.exists(f); i++) {
            System.gc();
            try { Thread.sleep(25); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return; }
            Files.deleteIfExists(f);
        }
    }

    @Test
    @DisplayName("extensión no soportada → IllegalArgumentException")
    void formatoNoSoportado() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("action", "extract_text", "path", tmp.resolve("a.txt").toString())));
        assertTrue(e.getMessage().contains("Formato no soportado"), e.getMessage());
    }

    @Test
    @DisplayName("fichero inexistente → RuntimeException")
    void noExiste() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(Map.of("action", "extract_text", "path", tmp.resolve("no_hay.docx").toString())));
        assertTrue(e.getMessage().contains("No existe el fichero"), e.getMessage());
    }
}