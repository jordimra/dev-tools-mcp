package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta diff (spec diff): compare (LCS), patch unificado y apply exacto.
 * Fixtures sintéticos en @TempDir.
 */
class DiffToolTest {

    private final DiffTool tool = new DiffTool();

    @TempDir
    Path tmp;

    private static final String A = "uno\ndos\ntres\ncuatro\n";
    private static final String B = "uno\ndos-b\ntres\ncinco\n";

    @Test
    @DisplayName("compare: entradas idénticas → 0 diferencias")
    void identical() {
        String out = tool.execute(Map.of(
            "action", "compare", "text_a", "x\ny\n", "text_b", "x\ny\n"));
        assertTrue(out.contains("0 diferencias"), out);
    }

    @Test
    @DisplayName("compare: líneas eliminadas (-) y añadidas (+) con recuento")
    void addedAndRemoved() {
        String out = tool.execute(Map.of("action", "compare", "text_a", A, "text_b", B));
        assertTrue(out.contains("- dos"), out);
        assertTrue(out.contains("+ dos-b"), out);
        assertTrue(out.contains("+ cinco"), out);
        assertTrue(out.contains("- cuatro"), out);
        assertTrue(out.contains("2 eliminada(s), 2 añadida(s), 2 sin cambios"), out);
    }

    @Test
    @DisplayName("compare: sobre ficheros")
    void compareFiles() throws IOException {
        Path fa = tmp.resolve("a.txt");
        Path fb = tmp.resolve("b.txt");
        Files.writeString(fa, "1\n2\n");
        Files.writeString(fb, "1\n3\n");

        String out = tool.execute(Map.of(
            "action", "compare", "path_a", fa.toString(), "path_b", fb.toString()));
        assertTrue(out.contains("- 2"), out);
        assertTrue(out.contains("+ 3"), out);
    }

    @Test
    @DisplayName("compare: diff > 2000 líneas → aviso de límite")
    void truncation2000() {
        var sbA = new StringBuilder();
        var sbB = new StringBuilder();
        for (int i = 0; i < 1500; i++) {
            sbA.append("a").append(i).append('\n');
            sbB.append("b").append(i).append('\n');
        }
        String out = tool.execute(Map.of(
            "action", "compare", "text_a", sbA.toString(), "text_b", sbB.toString()));
        assertTrue(out.contains("límite alcanzado"), out);
        assertTrue(out.contains("2000 líneas de diff"), out);
    }

    @Test
    @DisplayName("patch: cabeceras ---/+++ y hunks @@")
    void patchValid() {
        String out = tool.execute(Map.of(
            "action", "patch", "text_a", A, "text_b", B,
            "from", "orig.txt", "to", "nuevo.txt"));
        assertTrue(out.startsWith("--- orig.txt\n+++ nuevo.txt"), out);
        assertTrue(out.contains("@@ -1,4 +1,4 @@"), out);
        assertTrue(out.contains(" uno\n"), "línea de contexto con espacio: " + out);
        assertTrue(out.contains("-dos\n"), out);
        assertTrue(out.contains("+dos-b\n"), out);
        assertTrue(out.contains("-cuatro\n"), out);
        assertTrue(out.contains("+cinco\n"), out);
    }

    @Test
    @DisplayName("patch: entradas idénticas → mensaje de patch vacío")
    void patchIdentical() {
        String out = tool.execute(Map.of(
            "action", "patch", "text_a", "x\n", "text_b", "x\n"));
        assertTrue(out.contains("Sin diferencias"), out);
    }

    @Test
    @DisplayName("patch: contexto configurable (context=1)")
    void patchContext1() {
        String textA = "l1\nl2\nl3\nl4\nl5\nl6\n";
        String textB = "l1\nl2\nl3-B\nl4\nl5\nl6\n";
        String out = tool.execute(Map.of(
            "action", "patch", "text_a", textA, "text_b", textB, "context", 1));
        int hunkStart = out.indexOf("@@");
        String hunk = out.substring(hunkStart);
        assertTrue(hunk.contains(" l2\n"), "debe tener 1 línea de contexto anterior: " + hunk);
        assertTrue(hunk.contains(" l4\n"), "debe tener 1 línea de contexto posterior: " + hunk);
        assertTrue(!hunk.contains("l1"), "l1 no debe aparecer con contexto 1: " + hunk);
        assertTrue(!hunk.contains(" l5\n"), "l5 no debe aparecer con contexto 1: " + hunk);
    }

    @Test
    @DisplayName("apply: patch generado sobre A aplicado a A produce B (round-trip)")
    void applyRoundTrip() throws IOException {
        Path f = tmp.resolve("doc.txt");
        Files.writeString(f, A);

        String patch = tool.execute(Map.of("action", "patch", "text_a", A, "text_b", B));
        String out = tool.execute(Map.of("action", "apply", "path", f.toString(), "patch", patch));
        assertTrue(out.contains("1 hunk(s)") || out.contains("hunk(s)"), out);
        assertEquals(B, Files.readString(f), "el fichero debe quedar igual que B");
    }

    @Test
    @DisplayName("apply: patch válido actualiza el fichero e indica hunks")
    void applySuccess() throws IOException {
        Path f = tmp.resolve("doc.txt");
        Files.writeString(f, "uno\ndos\n");

        String out = tool.execute(Map.of(
            "action", "apply", "path", f.toString(),
            "patch", "--- doc.txt\n+++ doc.txt\n@@ -2,1 +2,1 @@\n-dos\n+tres\n"));
        assertTrue(out.contains("hunk(s)"), out);
        assertEquals("uno\ntres\n", Files.readString(f));
    }

    @Test
    @DisplayName("apply: contexto que no coincide → error con la posición y fichero intacto")
    void applyFailsFileUntouched() throws IOException {
        Path f = tmp.resolve("doc.txt");
        Files.writeString(f, "uno\ndos\n");
        String antes = Files.readString(f);

        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "apply", "path", f.toString(),
            "patch", "--- doc.txt\n+++ doc.txt\n@@ -2,1 +2,1 @@\n-otra\n+tres\n")));
        assertTrue(e.getMessage().contains("línea 2"), e.getMessage());
        assertTrue(e.getMessage().contains("no se aplica limpiamente"), e.getMessage());
        assertEquals(antes, Files.readString(f), "el fichero debe quedar sin modificar");
    }

    @Test
    @DisplayName("apply: varios hunks en el mismo fichero")
    void applyMultipleHunks() throws IOException {
        Path f = tmp.resolve("doc.txt");
        Files.writeString(f, "a1\na2\na3\na4\na5\n");

        String patch = tool.execute(Map.of(
            "action", "patch",
            "text_a", "a1\na2\na3\na4\na5\n",
            "text_b", "A1\na2\na3\na4\nB5\n", "context", 1));

        tool.execute(Map.of("action", "apply", "path", f.toString(), "patch", patch));
        assertEquals("A1\na2\na3\na4\nB5\n", Files.readString(f));
    }
}
