package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta json (spec json): parse/format, JSONPath (subconjunto) y
 * validación JSON Schema (subconjunto).
 */
class JsonToolTest {

    private final JsonTool tool = new JsonTool();

    @TempDir
    Path tmp;

    private static final String DOC =
        "{\"lista\":[{\"nombre\":\"Ana\",\"activo\":true}," +
        "{\"nombre\":\"Luis\",\"activo\":false}]}";

    @Test
    @DisplayName("format: pretty-print indentado")
    void prettyPrint() {
        String out = tool.execute(Map.of("action", "format", "json", "{\"a\":1,\"b\":[1,2]}"));
        assertTrue(out.contains("\"a\": 1"), out);
        assertTrue(out.contains("[\n    1"), out);
    }

    @Test
    @DisplayName("parse: de fichero")
    void parseFromFile() throws IOException {
        Path f = tmp.resolve("doc.json");
        Files.writeString(f, "{\"ok\":true}");
        String out = tool.execute(Map.of("action", "parse", "path", f.toString()));
        assertTrue(out.contains("\"ok\": true"), out);
    }

    @Test
    @DisplayName("JSON inválido → error")
    void invalidJson() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "format", "json", "{no json}")));
        assertTrue(e.getMessage().contains("JSON inválido"), e.getMessage());
    }

    @Test
    @DisplayName("jsonpath: $lista[0].nombre")
    void pathIndexed() {
        String out = tool.execute(Map.of("action", "jsonpath", "json", DOC, "expr", "$.lista[0].nombre"));
        assertTrue(out.contains("Ana"), out);
        assertTrue(!out.contains("Luis"), out);
    }

    @Test
    @DisplayName("jsonpath: búsqueda recursiva ..nombre")
    void recursivePath() {
        String out = tool.execute(Map.of("action", "jsonpath", "json", DOC, "expr", "$..nombre"));
        assertTrue(out.contains("Ana"), out);
        assertTrue(out.contains("Luis"), out);
    }

    @Test
    @DisplayName("jsonpath: filtro [?activo==true]")
    void filterPath() {
        String out = tool.execute(Map.of(
            "action", "jsonpath", "json", DOC, "expr", "$.lista[?activo==true]"));
        assertTrue(out.contains("Ana"), out);
        assertTrue(!out.contains("Luis"), out);
    }

    @Test
    @DisplayName("jsonpath: sin coincidencias → array vacío (no error)")
    void noMatch() {
        String out = tool.execute(Map.of(
            "action", "jsonpath", "json", DOC, "expr", "$.noexiste"));
        assertEquals("[]", out.strip());
    }

    @Test
    @DisplayName("jsonpath: sintaxis no soportada → error")
    void unsupportedSyntax() {
        assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "jsonpath", "json", DOC, "expr", "$.*")));
        assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "jsonpath", "json", DOC, "expr", "$.lista[?activo>1]")));
    }

    @Test
    @DisplayName("validate: violación de required y minLength con JSON pointer")
    void validationViolation() throws IOException {
        Path schema = tmp.resolve("s.json");
        Files.writeString(schema,
            "{\"type\":\"object\",\"required\":[\"nombre\",\"edad\"]," +
            "\"properties\":{\"nombre\":{\"type\":\"string\",\"minLength\":2}," +
            "\"edad\":{\"type\":\"integer\",\"minimum\":18}}}");

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "validate", "json", "{\"nombre\":\"A\"}", "schema", schema.toString())));
        assertTrue(e.getMessage().contains("edad"), e.getMessage());
        assertTrue(e.getMessage().contains("minLength") || e.getMessage().contains("/nombre"), e.getMessage());
    }

    @Test
    @DisplayName("validate: documento válido → éxito")
    void validationOk() throws IOException {
        Path schema = tmp.resolve("s.json");
        Files.writeString(schema,
            "{\"type\":\"object\",\"required\":[\"nombre\"]," +
            "\"properties\":{\"nombre\":{\"type\":\"string\"}}}");

        String out = tool.execute(Map.of(
            "action", "validate", "json", "{\"nombre\":\"Ana\"}", "schema", schema.toString()));
        assertTrue(out.contains("Validación exitosa"), out);
    }

    @Test
    @DisplayName("validate: keyword desconocida → error")
    void unknownKeyword() throws IOException {
        Path schema = tmp.resolve("s.json");
        Files.writeString(schema, "{\"const\":\"x\"}");

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "validate", "json", "{}", "schema", schema.toString())));
        assertTrue(e.getMessage().contains("const"), e.getMessage());
    }
}
