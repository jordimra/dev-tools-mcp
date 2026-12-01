package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta excel (spec excel). Tests de caracterización con libros
 * sintéticos .xlsx/.xls en @TempDir creados por el propio tool. Captura el
 * quirk Q-01 (find case-insensitive pero sensible a acentos).
 * Nota: "Filas 1\u20133" y "\u2190 activa" usan escapes unicode para
 * coincidir exactamente con la salida de la herramienta.
 */
class ExcelToolTest {

    private final ExcelTool tool = new ExcelTool();

    @TempDir
    Path tmp;

    /** Crea un .xlsx de 3×2 con cabecera y datos numéricos/texto. */
    private Path crearXlsx() {
        Path f = tmp.resolve("libro.xlsx");
        tool.execute(Map.of("action", "create", "path", f.toString(),
                "title", "Libro",
                "values", List.of(
                        List.of("nombre", "valor"),
                        List.of("Alpha", "10"),
                        List.of("Beta", "2.5"))));
        return f;
    }

    @Test
    @DisplayName("create: .xlsx con hoja, título y celdas escritas")
    void createXlsx() {
        Path f = tmp.resolve("nuevo.xlsx");
        String out = tool.execute(Map.of("action", "create", "path", f.toString(),
                "title", "Mi Libro", "values", List.of(List.of("a", "1"))));
        assertTrue(out.contains("Creado"), out);
        assertTrue(out.contains("hoja: Hoja1"), out);
        assertTrue(out.contains("2 celdas escritas"), out);
        assertTrue(Files.exists(f));
    }

    @Test
    @DisplayName("create: .xls (BIFF8) legible por read_sheet")
    void createXls() {
        Path f = tmp.resolve("viejo.xls");
        String out = tool.execute(Map.of("action", "create", "path", f.toString(),
                "values", List.of(List.of("x", "10"))));
        assertTrue(out.contains("Creado"), out);
        String read = tool.execute(Map.of("action", "read_sheet", "path", f.toString()));
        assertTrue(read.contains("10"), read);
        String info = tool.execute(Map.of("action", "info", "path", f.toString()));
        assertTrue(info.contains("Formato:   .xls (BIFF8)"), info);
    }

    @Test
    @DisplayName("create .xls con título: aviso (título no aplicado en BIFF8)")
    void createXlsTitleAviso() {
        Path f = tmp.resolve("aviso.xls");
        String out = tool.execute(Map.of("action", "create", "path", f.toString(),
                "title", "T", "values", List.of(List.of("a"))));
        assertTrue(out.contains("[aviso: título no aplicado en .xls]"), out);
    }

    @Test
    @DisplayName("create: extensión no soportada → IllegalArgumentException")
    void createRechazaExtension() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("action", "create", "path", tmp.resolve("x.txt").toString())));
        assertTrue(e.getMessage().contains("solo soporta .xlsx o .xls"), e.getMessage());
    }

    @Test
    @DisplayName("create: fichero existente sin overwrite → error; con overwrite sí")
    void createExistente() {
        Path f = crearXlsx();
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(Map.of("action", "create", "path", f.toString())));
        assertTrue(e.getMessage().contains("El fichero ya existe"), e.getMessage());
        String out = tool.execute(Map.of("action", "create", "path", f.toString(),
                "values", List.of(List.of("b")), "overwrite", true));
        assertTrue(out.contains("Creado"), out);
    }

    @Test
    @DisplayName("list_sheets: índice, nombre, hoja activa y filas aprox.")
    void listSheets() {
        Path f = crearXlsx();
        String out = tool.execute(Map.of("action", "list_sheets", "path", f.toString()));
        assertTrue(out.contains("1 hoja(s)"), out);
        assertTrue(out.contains("[0]  Hoja1"), out);
        assertTrue(out.contains("\u2190 activa"), out);
        assertTrue(out.contains("(3 filas aprox.)"), out);
    }

    @Test
    @DisplayName("read_sheet: valores numéricos y de texto formateados")
    void readSheet() {
        Path f = crearXlsx();
        String out = tool.execute(Map.of("action", "read_sheet", "path", f.toString()));
        assertTrue(out.contains("Hoja: Hoja1"), out);
        assertTrue(out.contains("Filas 1\u20133"), out);
        assertTrue(out.contains("Alpha"), out);
        assertTrue(out.contains("10"), "numérico entero sin decimal: " + out);
        assertTrue(out.contains("2.5"), out);
    }

    @Test
    @DisplayName("read_sheet: más de 200 filas → truncado con aviso (max_rows por defecto)")
    void readSheetTruncado() {
        Path f = tmp.resolve("grande.xlsx");
        var vals = new ArrayList<List<Object>>();
        for (int i = 1; i <= 250; i++) vals.add(List.of("fila-" + i));
        tool.execute(Map.of("action", "create", "path", f.toString(), "values", vals));
        String out = tool.execute(Map.of("action", "read_sheet", "path", f.toString()));
        assertTrue(out.contains("(truncado a 200 filas)"), out);
        assertTrue(out.contains("fila-200"), out);
        assertFalse(out.contains("fila-201"), "la fila 201 no debe aparecer: " + out);
    }

    @Test
    @DisplayName("read_sheet: hoja vacía → mensaje")
    void readSheetVacia() {
        Path f = tmp.resolve("vacio.xlsx");
        tool.execute(Map.of("action", "create", "path", f.toString()));
        String out = tool.execute(Map.of("action", "read_sheet", "path", f.toString()));
        assertTrue(out.contains("La hoja 'Hoja1' está vacía."), out);
    }

    @Test
    @DisplayName("read_range: rango A1:B2 con datos; rango vacío con mensaje")
    void readRange() {
        Path f = crearXlsx();
        String out = tool.execute(Map.of("action", "read_range", "path", f.toString(), "range", "A1:B2"));
        assertTrue(out.contains("Rango: A1:B2"), out);
        assertTrue(out.contains("nombre"), out);
        assertTrue(out.contains("Alpha"), out);

        String vacio = tool.execute(Map.of("action", "read_range", "path", f.toString(), "range", "A5:B6"));
        assertTrue(vacio.contains("(sin datos en este rango)"), vacio);
    }

    @Test
    @DisplayName("read_sheet: columna inicial vacía → tabla sin error de formateo (regresión %-0s)")
    void readSheetColumnaVacia() {
        Path f = tmp.resolve("colvacia.xlsx");
        tool.execute(Map.of("action", "create", "path", f.toString(),
                "values", Arrays.asList(
                        Arrays.asList(null, "colB1"),
                        Arrays.asList(null, "colB2"))));
        String out = tool.execute(Map.of("action", "read_sheet", "path", f.toString()));
        assertTrue(out.contains("Hoja: Hoja1"), out);
        assertTrue(out.contains("colB1"), out);
        assertTrue(out.contains("colB2"), out);
        assertFalse(out.contains("%-0s"), "debe devolver la tabla, no el error de formateo: " + out);
    }

    @Test
    @DisplayName("read_range: columna interior vacía → tabla sin error de formateo (regresión %-0s)")
    void readRangeColumnaVacia() {
        Path f = tmp.resolve("rangovacio.xlsx");
        tool.execute(Map.of("action", "create", "path", f.toString(),
                "values", Arrays.asList(
                        Arrays.asList("a1", null, "c1"),
                        Arrays.asList("a2", null, "c2"),
                        Arrays.asList("a3", null, "c3"))));
        String out = tool.execute(Map.of("action", "read_range", "path", f.toString(), "range", "A1:C3"));
        assertTrue(out.contains("Rango: A1:C3"), out);
        assertTrue(out.contains("a1"), out);
        assertTrue(out.contains("c3"), out);
        assertFalse(out.contains("%-0s"), "debe devolver la tabla, no el error de formateo: " + out);
    }

    @Test
    @DisplayName("cell_info: celda de texto y celda numérica")
    void cellInfo() {
        Path f = crearXlsx();
        String texto = tool.execute(Map.of("action", "cell_info", "path", f.toString(), "cell", "A1"));
        assertTrue(texto.contains("Tipo:   texto"), texto);
        assertTrue(texto.contains("Valor:  nombre"), texto);

        String num = tool.execute(Map.of("action", "cell_info", "path", f.toString(), "cell", "B2"));
        assertTrue(num.contains("Tipo:   numérico"), num);
        assertTrue(num.contains("Valor:  10"), num);
    }

    @Test
    @DisplayName("write_cell: numérico persistido y legible")
    void writeCellNumerico() {
        Path f = crearXlsx();
        String out = tool.execute(Map.of("action", "write_cell", "path", f.toString(),
                "cell", "C1", "value", "42"));
        assertTrue(out.contains("Escrito '42' en C1"), out);
        String info = tool.execute(Map.of("action", "cell_info", "path", f.toString(), "cell", "C1"));
        assertTrue(info.contains("Tipo:   numérico"), info);
        assertTrue(info.contains("Valor:  42"), info);
    }

    @Test
    @DisplayName("write_cell: fórmula guardada y evaluada")
    void writeCellFormula() {
        Path f = crearXlsx();
        tool.execute(Map.of("action", "write_cell", "path", f.toString(),
                "cell", "C1", "value", "=SUM(B2:B3)"));
        String info = tool.execute(Map.of("action", "cell_info", "path", f.toString(), "cell", "C1"));
        assertTrue(info.contains("Tipo:   fórmula"), info);
        assertTrue(info.contains("Fórmula: =SUM(B2:B3)"), info);
        assertTrue(info.contains("Resultado calculado: 12.5"), info);
    }

    @Test
    @DisplayName("write_cell: booleano detectado")
    void writeCellBooleano() {
        Path f = crearXlsx();
        tool.execute(Map.of("action", "write_cell", "path", f.toString(), "cell", "C1", "value", "true"));
        String info = tool.execute(Map.of("action", "cell_info", "path", f.toString(), "cell", "C1"));
        assertTrue(info.contains("Tipo:   booleano"), info);
        assertTrue(info.contains("Valor:  true"), info);
    }

    @Test
    @DisplayName("find + Q-01: «beta»→Beta sí (CI); «alfa»→Álfa NO (acentos sensibles)")
    void findQ01Acentos() {
        Path f = tmp.resolve("acentos.xlsx");
        tool.execute(Map.of("action", "create", "path", f.toString(),
                "values", List.of(List.of("Álfa"), List.of("Beta"))));

        String si = tool.execute(Map.of("action", "find", "path", f.toString(), "pattern", "beta"));
        assertTrue(si.contains("1 coincidencia(s)"), "case-insensitive sí: " + si);

        String no = tool.execute(Map.of("action", "find", "path", f.toString(), "pattern", "alfa"));
        assertTrue(no.contains("Sin coincidencias para «alfa»"),
                "Q-01: acentos NO plegados, «alfa» no encuentra «Álfa»: " + no);

        String si2 = tool.execute(Map.of("action", "find", "path", f.toString(), "pattern", "Álfa"));
        assertTrue(si2.contains("1 coincidencia(s)"), si2);
    }

    @Test
    @DisplayName("info: formato OOXML, hojas y título")
    void info() {
        Path f = crearXlsx();
        String out = tool.execute(Map.of("action", "info", "path", f.toString()));
        assertTrue(out.contains("Formato:   .xlsx (OOXML)"), out);
        assertTrue(out.contains("Hojas:     1"), out);
        assertTrue(out.contains("Título:    Libro"), out);
    }

    @Test
    @DisplayName("detección de formato: .txt → IllegalArgumentException")
    void formatoNoReconocido() throws IOException {
        Path f = tmp.resolve("noes.xlsx.txt");
        Files.writeString(f, "texto plano");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(Map.of("action", "list_sheets", "path", f.toString())));
        assertTrue(e.getMessage().contains("Formato no reconocido"), e.getMessage());
    }

    @Test
    @DisplayName("fichero inexistente → RuntimeException")
    void noExiste() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(Map.of("action", "list_sheets", "path", tmp.resolve("no_hay.xlsx").toString())));
        assertTrue(e.getMessage().contains("No existe el fichero"), e.getMessage());
    }
}