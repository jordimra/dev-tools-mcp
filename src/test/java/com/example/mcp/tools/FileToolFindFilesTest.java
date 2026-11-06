package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regresión D-02 (DEC-2, spec file «Búsqueda de ficheros por nombre»):
 * find_files con glob `*` y `?` debe funcionar.
 * Fixtures sintéticos en @TempDir (nunca datos reales del usuario).
 */
class FileToolFindFilesTest {

    @TempDir
    Path tmp;

    private final FileTool tool = new FileTool();

    @Test
    @DisplayName("F-06: glob *.txt encuentra filetest.txt")
    void f06_globStar() throws IOException {
        Path sub = Files.createDirectories(tmp.resolve("sub"));
        Files.writeString(tmp.resolve("notes.md"), "md");
        Files.writeString(sub.resolve("filetest.txt"), "txt");

        String out = tool.execute(Map.of(
            "action",  "find_files",
            "path",    tmp.toString(),
            "pattern", "*.txt"));

        assertTrue(out.contains("filetest.txt"), out);
        assertFalse(out.contains("notes.md"), out);
    }

    @Test
    @DisplayName("F-06 (b): glob con ? (un carácter exacto)")
    void f06b_globQuestion() throws IOException {
        Files.createDirectories(tmp.resolve("d"));
        Files.writeString(tmp.resolve("a1.log"), "x");
        Files.writeString(tmp.resolve("a22.log"), "x");
        Files.writeString(tmp.resolve("b1.log"), "x");

        String out = tool.execute(Map.of(
            "action",  "find_files",
            "path",    tmp.toString(),
            "pattern", "a?.log"));

        assertTrue(out.contains("a1.log"), out);
        assertFalse(out.contains("a22.log"), out);
        assertFalse(out.contains("b1.log"), out);
    }

    @Test
    @DisplayName("F-07: regex .*\\.txt sigue funcionando")
    void f07_regex() throws IOException {
        Path sub = Files.createDirectories(tmp.resolve("sub"));
        Files.writeString(tmp.resolve("other.md"), "md");
        Files.writeString(sub.resolve("filetest.txt"), "txt");

        String out = tool.execute(Map.of(
            "action",  "find_files",
            "path",    tmp.toString(),
            "pattern", ".*\\.txt",
            "regex",   true));

        assertTrue(out.contains("filetest.txt"), out);
    }

    @Test
    @DisplayName("Línea base: patrón literal parcial sigue funcionando")
    void literalPartial() throws IOException {
        Path sub = Files.createDirectories(tmp.resolve("sub"));
        Files.writeString(sub.resolve("filetest.txt"), "txt");

        String out = tool.execute(Map.of(
            "action",  "find_files",
            "path",    tmp.toString(),
            "pattern", "filetest"));

        assertTrue(out.contains("filetest.txt"), out);
    }
}
