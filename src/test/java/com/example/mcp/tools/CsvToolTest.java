package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta csv (spec csv). Fixtures sintéticos en @TempDir.
 */
class CsvToolTest {

    private final CsvTool tool = new CsvTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("read: cabecera + filas + recuento")
    void readWithHeader() throws IOException {
        Path f = tmp.resolve("a.csv");
        Files.writeString(f, "ciudad,poblacion\nMadrid,3300000\nSevilla,700000\n");

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("ciudad"), out);
        assertTrue(out.contains("Madrid"), out);
        assertTrue(out.contains("2 fila(s)"), out);
    }

    @Test
    @DisplayName("read: campos entre comillas (con comas)")
    void quotedFields() throws IOException {
        Path f = tmp.resolve("q.csv");
        Files.writeString(f, "name,desc\n\"x, y\",\"hola, mundo\"\n");

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("x, y"), out);
        assertTrue(out.contains("hola, mundo"), out);
    }

    @Test
    @DisplayName("read: truncado a 500 filas con aviso")
    void rowLimit() throws IOException {
        Path f = tmp.resolve("big.csv");
        var sb = new StringBuilder("n\n");
        for (int i = 1; i <= 600; i++) sb.append(i).append('\n');
        Files.writeString(f, sb.toString());

        String out = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(out.contains("límite de 500 filas alcanzado"), out);
        assertTrue(out.contains("500 fila(s)"), out);
        assertTrue(!out.contains("\n501\n"), "no debe aparecer la fila 501");
        assertTrue(!out.contains("\n600\n"), "no debe aparecer la fila 600");
    }

    @Test
    @DisplayName("read: límite personalizado max_rows")
    void customMaxRows() throws IOException {
        Path f = tmp.resolve("big2.csv");
        var sb = new StringBuilder("n\n");
        for (int i = 1; i <= 10; i++) sb.append(i).append('\n');
        Files.writeString(f, sb.toString());

        String out = tool.execute(Map.of("action", "read", "path", f.toString(), "max_rows", 3));
        assertTrue(out.contains("3 fila(s)"), out);
        assertTrue(out.contains("límite de 3 filas alcanzado"), out);
    }

    @Test
    @DisplayName("filter: igualdad case-insensitive")
    void filterEquality() throws IOException {
        Path f = tmp.resolve("c.csv");
        Files.writeString(f, "ciudad,valor\nMadrid,1\nSEVILLA,2\nAlicante,3\n");

        String out = tool.execute(Map.of(
            "action", "filter", "path", f.toString(),
            "column", "ciudad", "value", "madrid"));
        assertTrue(out.contains("1 fila(s) coincidente(s)"), out);
        assertTrue(out.contains("Madrid"), out);
        assertTrue(!out.contains("SEVILLA"), out);
    }

    @Test
    @DisplayName("filter: regex")
    void filterRegex() throws IOException {
        Path f = tmp.resolve("r.csv");
        Files.writeString(f, "id,nombre\n1,alpha\n2,beta\n3,alpha2\n");

        String out = tool.execute(Map.of(
            "action", "filter", "path", f.toString(),
            "column", "nombre", "value", "^alpha", "regex", true));
        assertTrue(out.contains("2 fila(s) coincidente(s)"), out);
    }

    @Test
    @DisplayName("filter: 0 filas sin error")
    void filterNoMatch() throws IOException {
        Path f = tmp.resolve("n.csv");
        Files.writeString(f, "a,b\n1,2\n");

        String out = assertDoesNotThrow(() -> tool.execute(Map.of(
            "action", "filter", "path", f.toString(),
            "column", "a", "value", "zzz")));
        assertTrue(out.contains("0 fila(s) coincidente(s)"), out);
    }

    @Test
    @DisplayName("write: UTF-8 con acentos y cabecera (round-trip)")
    void writeUtf8RoundTrip() throws IOException {
        Path f = tmp.resolve("w.csv");
        String out = tool.execute(Map.of(
            "action", "write", "path", f.toString(),
            "header", List.of("nombre", "ciudad"),
            "rows",   List.of(List.of("Ana García", "Madrid"), List.of("José", "Sevilla"))));
        assertTrue(out.contains("2 fila(s)"), out);

        String read = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(read.contains("Ana García"), read);
        assertTrue(read.contains("nombre"), read);
    }

    @Test
    @DisplayName("write: campos con comas se escapan correctamente")
    void writeEscaping() throws IOException {
        Path f = tmp.resolve("e.csv");
        tool.execute(Map.of(
            "action", "write", "path", f.toString(),
            "rows", List.of(List.of("hola, mundo", "x"))));

        String raw = Files.readString(f);
        assertTrue(raw.contains("\"hola, mundo\""), raw);

        String read = tool.execute(Map.of("action", "read", "path", f.toString()));
        assertTrue(read.contains("hola, mundo"), read);
    }

    @Test
    @DisplayName("write: crea directorios intermedios")
    void writeCreatesDirs() throws IOException {
        Path f = tmp.resolve("a/b/c/out.csv");
        tool.execute(Map.of(
            "action", "write", "path", f.toString(),
            "rows", List.of(List.of("1"))));
        assertTrue(Files.exists(f));
    }

    @Test
    @DisplayName("write: existente sin overwrite → error; con overwrite → reemplaza")
    void overwriteBehavior() throws IOException {
        Path f = tmp.resolve("o.csv");
        Files.writeString(f, "viejo\n");

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "write", "path", f.toString(),
                "rows", List.of(List.of("nuevo")))));
        assertTrue(e.getMessage().contains("overwrite"), e.getMessage());

        tool.execute(Map.of(
            "action", "write", "path", f.toString(),
            "rows", List.of(List.of("nuevo")), "overwrite", true));
        assertEquals("nuevo\n", Files.readString(f));
    }
}
