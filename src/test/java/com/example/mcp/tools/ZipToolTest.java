package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta zip (spec zip): create, list, extract con prevención zip-slip.
 * Fixtures sintéticos en @TempDir.
 */
class ZipToolTest {

    private final ZipTool tool = new ZipTool();

    @TempDir
    Path tmp;

    private Path sampleDir() throws IOException {
        Path dir = tmp.resolve("proyecto");
        Files.createDirectories(dir.resolve("sub"));
        Files.writeString(dir.resolve("raiz.txt"), "hola");
        Files.writeString(dir.resolve("sub").resolve("anidado.txt"), "adiós");
        return dir;
    }

    @Test
    @DisplayName("create: directorio recursivo con rutas relativas")
    void createDirectory() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");

        String out = tool.execute(Map.of(
            "action", "create", "path", dir.toString(), "dest", zip.toString()));
        assertTrue(out.contains("2 fichero(s)"), out);
        assertTrue(Files.exists(zip));

        String list = tool.execute(Map.of("action", "list", "path", zip.toString()));
        assertTrue(list.contains("raiz.txt"), list);
        assertTrue(list.contains("sub/anidado.txt"), list);
    }

    @Test
    @DisplayName("create: existente sin overwrite → error sugiriendo overwrite:true")
    void createExistingNoOverwrite() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));

        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "create", "path", dir.toString(), "dest", zip.toString())));
        assertTrue(e.getMessage().contains("overwrite:true"), e.getMessage());
    }

    @Test
    @DisplayName("create: existente con overwrite → reemplaza; crea directorios intermedios")
    void createOverwriteAndParents() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("a/b/out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));
        tool.execute(Map.of(
            "action", "create", "path", dir.toString(), "dest", zip.toString(), "overwrite", true));
        assertTrue(Files.exists(zip));
    }

    @Test
    @DisplayName("list: tabla con nombre, tipo, tamaños y fecha")
    void listTable() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));

        String out = tool.execute(Map.of("action", "list", "path", zip.toString()));
        assertTrue(out.contains("nombre"), out);
        assertTrue(out.contains("FILE"), out);
        assertTrue(out.contains("hola".length() + ""), out);
        assertTrue(out.contains("2 entrada(s)"), out);
    }

    @Test
    @DisplayName("list: un JAR (ZIP con nombre .jar) se lista")
    void listJar() throws IOException {
        Path jar = tmp.resolve("mi-app.jar");
        try (var zos = new ZipOutputStream(Files.newOutputStream(jar))) {
            zos.putNextEntry(new ZipEntry("META-INF/"));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("app/Main.class"));
            zos.write(new byte[]{1, 2, 3, 4});
            zos.closeEntry();
        }

        String out = tool.execute(Map.of("action", "list", "path", jar.toString()));
        assertTrue(out.contains("META-INF/"), out);
        assertTrue(out.contains("app/Main.class"), out);
        assertTrue(out.contains("2 entrada(s)"), out);
    }

    @Test
    @DisplayName("list: fichero corrupto → error indicando la corrupción")
    void listCorrupt() throws IOException {
        Path bad = tmp.resolve("bad.zip");
        Files.writeString(bad, "esto no es un zip");

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "list", "path", bad.toString())));
        assertTrue(e.getMessage().contains("corrupto") || e.getMessage().contains("ZIP"), e.getMessage());
    }

    @Test
    @DisplayName("extract: crea el directorio destino y las entradas")
    void extractToNewDir() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));

        Path dest = tmp.resolve("extraido/nuevo");
        String out = tool.execute(Map.of(
            "action", "extract", "path", zip.toString(), "dest", dest.toString()));
        assertTrue(out.contains("2 entrada(s)"), out);
        assertTrue(Files.readString(dest.resolve("raiz.txt")).equals("hola"));
        assertTrue(Files.readString(dest.resolve("sub/anidado.txt")).equals("adiós"));
    }

    @Test
    @DisplayName("extract: solo la entrada indicada")
    void extractSingleEntry() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));

        Path dest = tmp.resolve("solo");
        tool.execute(Map.of(
            "action", "extract", "path", zip.toString(), "dest", dest.toString(),
            "entry", "raiz.txt"));
        assertTrue(Files.exists(dest.resolve("raiz.txt")));
        assertFalse(Files.exists(dest.resolve("sub")), "la otra entrada no debe extraerse");
    }

    @Test
    @DisplayName("extract: entrada inexistente → error")
    void extractMissingEntry() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));

        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "extract", "path", zip.toString(), "dest", tmp.resolve("d"),
            "entry", "no-existe.txt")));
        assertTrue(e.getMessage().contains("no-existe.txt"), e.getMessage());
    }

    @Test
    @DisplayName("extract: entrada hostil ../ → rechazada y nada escrito")
    void zipSlipRejected() throws IOException {
        Path evil = tmp.resolve("evil.zip");
        try (var zos = new ZipOutputStream(Files.newOutputStream(evil))) {
            zos.putNextEntry(new ZipEntry("../malware.txt"));
            zos.write("hola".getBytes());
            zos.closeEntry();
        }
        Path dest = tmp.resolve("dest");
        Files.createDirectories(dest);

        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "extract", "path", evil.toString(), "dest", dest.toString())));
        assertTrue(e.getMessage().contains("../malware.txt"), e.getMessage());
        assertTrue(e.getMessage().contains("rechazada"), e.getMessage());
        assertFalse(Files.exists(tmp.resolve("malware.txt")), "no debe escribirse fuera de dest");
        assertFalse(Files.exists(dest.resolve("malware.txt")));
    }

    @Test
    @DisplayName("extract: destino existente sin overwrite → error; con overwrite → reemplaza")
    void extractOverwriteBehavior() throws IOException {
        Path dir = sampleDir();
        Path zip = tmp.resolve("out.zip");
        tool.execute(Map.of("action", "create", "path", dir.toString(), "dest", zip.toString()));

        Path dest = tmp.resolve("extraido");
        tool.execute(Map.of("action", "extract", "path", zip.toString(), "dest", dest.toString()));

        Files.writeString(dest.resolve("raiz.txt"), "modificado");
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "extract", "path", zip.toString(), "dest", dest.toString())));
        assertTrue(e.getMessage().contains("overwrite"), e.getMessage());
        assertTrue(Files.readString(dest.resolve("raiz.txt")).equals("modificado"),
            "sin overwrite el fichero no debe tocarse");

        tool.execute(Map.of(
            "action", "extract", "path", zip.toString(), "dest", dest.toString(), "overwrite", true));
        assertTrue(Files.readString(dest.resolve("raiz.txt")).equals("hola"));
    }
}
