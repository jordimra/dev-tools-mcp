package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta maven (spec maven): run, pom, deps.
 * - pom: sobre el propio proyecto (pom.xml del basedir)
 * - deps: sqlite-jdbc en el repositorio local (~/.m2/repository)
 * - run: goal validate sobre proyecto sintético en @TempDir
 * - errores: pom.xml inexistente, ruta sin POM
 */
class MavenToolTest {

    private final MavenTool tool = new MavenTool();

    @TempDir
    Path tmp;

    @Test
    @DisplayName("pom: GAV, dependencias y plugins del propio proyecto")
    void pomOwnProject() {
        String project = System.getProperty("user.dir");
        String out = tool.execute(Map.of("action", "pom", "path", project));

        assertTrue(out.contains("com.example:dev-tools-mcp:2.0.0"), "GAV: " + out);
        assertTrue(out.contains("sqlite-jdbc"), out);
        assertTrue(out.contains("junit-jupiter"), out);
        assertTrue(out.contains("test"), "scope test de junit: " + out);
        assertTrue(out.contains("maven-surefire-plugin"), "plugins: " + out);
        // cambio-ocr-tika-parser (design D1): se sustituyó FastOCR por tika-parser-ocr-module + tika-core
        assertTrue(out.contains("tika-parser-ocr-module"), out);
        assertTrue(out.contains("tika-core"), out);
        // change migrate-to-official-mcp-sdk (tarea 1.2): +3 dependencias SDK
        // (mcp-core, mcp-json-jackson2, log4j-slf4j2-impl)
        // change add-yaml-tool (tarea 1.1): +snakeyaml 2.3 (YamlTool; design D1)
        assertTrue(out.contains("12 dependencia(s)"), out);
        assertTrue(out.contains("snakeyaml"), out);
        assertTrue(out.contains("2 plugin(s)"), out);
    }

    @Test
    @DisplayName("pom: ruta sin pom.xml → error incluyendo la ruta")
    void pomMissing() {
        Path dir = tmp.resolve("sin-pom");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "pom", "path", dir.toString())));
        assertTrue(e.getMessage().contains("pom.xml"), e.getMessage());
        assertTrue(e.getMessage().contains("sin-pom"), e.getMessage());
    }

    @Test
    @DisplayName("deps: sqlite-jdbc en el repositorio local → versión y ruta")
    void depsSqliteJdbc() {
        String out = tool.execute(Map.of("action", "deps", "artifactId", "sqlite-jdbc"));
        assertTrue(out.contains("3.47.0.0"), "versión instalada: " + out);
        assertTrue(out.contains("jar instalado"), out);
        assertTrue(out.contains("sqlite-jdbc"), out);
    }

    @Test
    @DisplayName("deps: con groupId y versión inexistente → ninguna coincide")
    void depsVersionNotInstalled() {
        String out = tool.execute(Map.of(
            "action", "deps", "groupId", "org.xerial",
            "artifactId", "sqlite-jdbc", "version", "99.99.99"));
        assertTrue(out.contains("Ninguna versión coincide"), out);
    }

    @Test
    @DisplayName("deps: artifactId inexistente → no se encontró ninguna versión")
    void depsNotFound() {
        String out = tool.execute(Map.of("action", "deps", "artifactId", "no-existe-artefacto-xyz"));
        assertTrue(out.contains("No se encontró ninguna versión"), out);
    }

    @Test
    @DisplayName("deps: falta artifactId → error")
    void depsMissingArtifactId() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "deps", "groupId", "org.xerial")));
        assertTrue(e.getMessage().contains("artifactId"), e.getMessage());
    }

    @Test
    @DisplayName("run: goal validate sobre proyecto sintético → exit 0")
    void runValidateSynthetic() throws IOException {
        Path proj = tmp.resolve("proyecto");
        Files.createDirectories(proj);
        Files.writeString(proj.resolve("pom.xml"),
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<project xmlns=\"http://maven.apache.org/POM/4.0.0\">\n" +
            "  <modelVersion>4.0.0</modelVersion>\n" +
            "  <groupId>t</groupId><artifactId>t</artifactId><version>1.0</version>\n" +
            "</project>\n");

        String out = tool.execute(Map.of("action", "run", "goal", "validate", "path", proj.toString()));
        assertTrue(out.contains("Código de salida: 0"), out);
    }

    @Test
    @DisplayName("run: directorio sin pom.xml → fallo de Maven reportado")
    void runWithoutPom() throws IOException {
        Path dir = tmp.resolve("sin-pom-run");
        Files.createDirectories(dir);

        String out = tool.execute(Map.of("action", "run", "goal", "validate", "path", dir.toString()));
        assertTrue(out.contains("Fallo de Maven"), out);
        assertTrue(!out.contains("Código de salida: 0\n"), out);
    }

    @Test
    @DisplayName("run: falta goal → error")
    void runMissingGoal() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "run")));
        assertTrue(e.getMessage().contains("goal"), e.getMessage());
    }

    @Test
    @DisplayName("run: ruta inexistente → error")
    void runPathMissing() {
        var e = assertThrows(IllegalArgumentException.class, () -> tool.execute(Map.of(
            "action", "run", "goal", "validate", "path", tmp.resolve("no-existe").toString())));
        assertTrue(e.getMessage().contains("No existe el proyecto"), e.getMessage());
    }
}
