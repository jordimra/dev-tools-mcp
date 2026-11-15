package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta yaml (spec yaml, change add-yaml-tool). Fixtures sintéticos en
 * @TempDir, sin red (design D6). Los errores de herramienta llegan como
 * IllegalArgumentException (ToolAdapter los convierte en isError:true).
 */
class YamlToolTest {

    private final YamlTool tool = new YamlTool();

    @TempDir
    Path tmp;

    private String parse(String yaml) {
        return tool.execute(Map.of("action", "parse", "yaml", yaml));
    }

    private String format(String yaml) {
        return tool.execute(Map.of("action", "format", "yaml", yaml));
    }

    // ------------------------------------------------------------------
    // parse (requirement «Parseo de YAML a JSON»)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("parse: YAML válido → JSON canónico pretty-print (indentación 2, orden de claves)")
    void parseValidoJsonCanónico() {
        String out = parse("b: 2\na:\n  x: [1, 2]\n");
        assertTrue(out.startsWith("{"), out);
        assertTrue(out.contains("\n  \"b\": 2,"), "clave b al nivel 1: " + out);
        assertTrue(out.contains("\n  \"a\": {"), "clave a al nivel 1: " + out);
        assertTrue(out.contains("\n    \"x\": ["), "lista al nivel 2: " + out);
        assertTrue(out.contains("\n      1,"), "elemento al nivel 3: " + out);
        // Orden de claves del documento: b antes que a
        assertTrue(out.indexOf("\"b\"") < out.indexOf("\"a\""), "orden de documento: " + out);
    }

    @Test
    @DisplayName("parse: error de sintaxis → isError con línea/columna y mensaje acotado")
    void parseErrorSintaxisLineaColumna() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> parse("a: [1, 2\nb: 3"));
        assertTrue(e.getMessage().contains("YAML inválido"), e.getMessage());
        assertTrue(e.getMessage().contains("line"), "debe indicar la línea: " + e.getMessage());
        assertTrue(e.getMessage().contains("column"), "debe indicar la columna: " + e.getMessage());
        assertTrue(e.getMessage().length() < 600,
            "mensaje acotado a ~500: " + e.getMessage().length());
    }

    @Test
    @DisplayName("parse: documento vacío o solo espacios → null")
    void parseDocumentoVacio() {
        assertEquals("null", parse("   \n  \n"));
        assertEquals("null", parse(""));
    }

    @Test
    @DisplayName("parse: salida sobre 100 000 caracteres → acotada con aviso del límite")
    void parseSalidaTruncada() {
        String out = parse("k: " + "x".repeat(150_000) + "\n");
        assertTrue(out.contains("(salida truncada a 100000 caracteres — límite alcanzado)"),
            "aviso de truncamiento: " + out.length());
        assertTrue(out.length() < 101_000, "la salida debe estar acotada: " + out.length());
    }

    @Test
    @DisplayName("parse: entrada por 'file' (fichero YAML en @TempDir)")
    void parsePorFichero() throws Exception {
        Path f = tmp.resolve("doc.yaml");
        Files.writeString(f, "hola: mundo\ncifra: 7\n");
        String out = tool.execute(Map.of("action", "parse", "file", f.toString()));
        assertTrue(out.contains("\"hola\": \"mundo\""), out);
        assertTrue(out.contains("\"cifra\": 7"), out);
    }

    @Test
    @DisplayName("parse sin 'yaml' ni 'file' → isError indicando los parámetros")
    void parseSinParametros() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "parse")));
        assertTrue(e.getMessage().contains("'yaml'"), e.getMessage());
        assertTrue(e.getMessage().contains("'file'"), e.getMessage());
    }

    // ------------------------------------------------------------------
    // format (requirement «Formateo YAML normalizado»)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("format: indentación irregular (4/8 espacios) → block estable de 2 espacios")
    void formatIndentacionIrregular() {
        String out = format("a:\n    b: 1\n    c:\n        - x\n        - y\n");
        assertTrue(out.contains("a:\n  b: 1"), "indentación de 2 espacios: " + out);
        // Estilo block de snakeyaml 2.x: los items de lista se alinean al nivel
        // de la clave (2 espacios); la indentación de 8 espacios desaparece.
        assertTrue(out.contains("  c:\n  - x"), "lista a 2 espacios: " + out);
        assertTrue(out.contains("  - y"), out);
        // No debe aparecer indentación de 4+ espacios
        assertTrue(!out.lines().anyMatch(l -> l.startsWith("    ")),
            "sin indentaciones de 4+ espacios: " + out);
    }

    @Test
    @DisplayName("format: JSON válido (subconjunto YAML 1.2) → YAML normalizado")
    void formatJsonValidoComoEntrada() {
        String out = format("{\"b\": 2, \"a\": \"hola\"}");
        assertTrue(out.contains("b: 2"), out);
        assertTrue(out.contains("a: hola"), out);
        assertTrue(!out.contains("{"), "no debe quedar sintaxis flow JSON: " + out);
    }

    @Test
    @DisplayName("format: YAML inválido → isError con línea/columna")
    void formatInvalidoIsError() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> format("a: [1, 2\nb: 3"));
        assertTrue(e.getMessage().contains("YAML inválido"), e.getMessage());
        assertTrue(e.getMessage().contains("line"), e.getMessage());
    }

    @Test
    @DisplayName("format: documento vacío → null")
    void formatDocumentoVacio() {
        assertEquals("null", format("").strip());
    }

    // ------------------------------------------------------------------
    // query (requirement «Consulta por ruta de claves»)
    // ------------------------------------------------------------------

    private String query(String yaml, String route) {
        return tool.execute(Map.of("action", "query", "yaml", yaml, "route", route));
    }

    @Test
    @DisplayName("query: ruta anidada a.b.0.c → array con el valor de c")
    void queryRutaAnidada() {
        String out = query("a:\n  b:\n    - c: uno\n      d: 2\n    - c: dos\n", "a.b.0.c");
        assertTrue(out.startsWith("["), "array JSON: " + out);
        assertTrue(out.contains("uno"), out);
        // un solo elemento: el c del primer objeto de la lista
        assertTrue(out.lines().count() == 3, "array de un elemento: " + out);
    }

    @Test
    @DisplayName("query: ruta que resuelve a lista → array con cada elemento")
    void queryResuelveAColeccion() {
        String out = query("items:\n  - x\n  - y\n  - z\n", "items");
        assertTrue(out.contains("x") && out.contains("y") && out.contains("z"), out);
        // tres elementos: tres líneas entre '[' y ']'
        assertEquals(5, out.lines().count(), "[" + out.lines().count() + "]: " + out);
    }

    @Test
    @DisplayName("query: ruta inexistente → array vacío (no es error)")
    void querySinCoincidencias() {
        assertEquals("[]", query("a: 1\n", "b.c.d"));
    }

    @Test
    @DisplayName("query: más de 200 resultados → los 200 primeros con aviso de truncamiento")
    void queryResultadosAcotados() {
        var sb = new StringBuilder("lista:\n");
        for (int i = 0; i < 250; i++) sb.append("  - item").append(i).append('\n');
        String out = query(sb.toString(), "lista");
        assertTrue(out.contains("item199"), "incluye el 200º resultado: " + out.length());
        assertTrue(!out.contains("item200"), "no incluye el 201º: ");
        assertTrue(out.contains("(query truncada a 200 resultados — límite alcanzado)"),
            "aviso de truncamiento");
    }

    @Test
    @DisplayName("query: índice negativo → isError indicando el segmento no soportado")
    void queryIndiceNegativo() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> query("lista:\n  - a\n", "lista.-1"));
        assertTrue(e.getMessage().contains("no soportado"), e.getMessage());
        assertTrue(e.getMessage().contains("-1"), e.getMessage());
    }

    @Test
    @DisplayName("query sin 'route' → isError por parámetro faltante")
    void querySinRoute() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "query", "yaml", "a: 1")));
        assertTrue(e.getMessage().contains("route"), e.getMessage());
    }

    // ------------------------------------------------------------------
    // validate (requirement «Validación de sintaxis»)
    // ------------------------------------------------------------------

    private String validate(String yaml) {
        return tool.execute(Map.of("action", "validate", "yaml", yaml));
    }

    @Test
    @DisplayName("validate: documento válido → validación exitosa")
    void validateDocumentoValido() {
        String out = validate("a: 1\nb: [1, 2]\n");
        assertTrue(out.contains("Validación exitosa"), out);
    }

    @Test
    @DisplayName("validate: sintaxis inválida → isError con línea/columna")
    void validateErrorSintaxis() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> validate("a: [1, 2\nb: 3"));
        assertTrue(e.getMessage().contains("YAML inválido"), e.getMessage());
        assertTrue(e.getMessage().contains("line"), e.getMessage());
        assertTrue(e.getMessage().contains("column"), e.getMessage());
    }

    @Test
    @DisplayName("validate: multipágina → informa de los documentos (se procesa el primero)")
    void validateMultipagina() {
        String out = validate("a: 1\n---\nb: 2\n---\nc: 3\n");
        assertTrue(out.contains("Validación exitosa"), out);
        assertTrue(out.contains("multipágina"), out);
        assertTrue(out.contains("3 documentos"), out);
        // Comportamiento documentado: parse solo devuelve el primer documento
        String parsed = parse("a: 1\n---\nb: 2\n");
        assertTrue(parsed.contains("\"a\": 1"), parsed);
        assertTrue(!parsed.contains("\"b\""), "solo el primer documento: " + parsed);
    }

    // ------------------------------------------------------------------
    // Características soportadas del parser (requirement del parser)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("parser: anclas y alias → el alias se resuelve al valor anclado")
    void parserAnclasYAlias() {
        String out = parse("base: &x\n  h: 1\n  w: 2\ncopia: *x\n");
        int h1 = out.indexOf("\"h\": 1");
        assertTrue(h1 >= 0, out);
        assertTrue(out.indexOf("\"h\": 1", h1 + 1) > 0, "dos copias (ancla + alias): " + out);
        assertTrue(out.contains("\"copia\""), out);
    }

    @Test
    @DisplayName("parser: escalares en bloque (| y >) → parse y format preservan el contenido")
    void parserEscalarMultilinea() {
        // Literal (|): saltos de línea preservados.
        String yaml = "texto: |\n  linea1\n  linea2\n";
        String parsed = parse(yaml);
        assertTrue(parsed.contains("linea1"), parsed);
        assertTrue(parsed.contains("linea2"), parsed);
        String formatted = format(yaml);
        assertTrue(formatted.contains("linea1"), formatted);
        assertTrue(formatted.contains("linea2"), formatted);
        // Plegado (>): el parser pliega los saltos en espacios; parse y format
        // deben conservar el contenido plegado.
        String folded = parse("nota: >\n  linea1\n  linea2\n");
        assertTrue(folded.contains("linea1 linea2"), "escalar plegado: " + folded);
        String foldedFmt = format("nota: >\n  linea1\n  linea2\n");
        assertTrue(foldedFmt.contains("linea1 linea2"), "escalar plegado: " + foldedFmt);
    }

    @Test
    @DisplayName("parser: tag desconocido → isError con el mensaje del parser")
    void parserTagDesconocido() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> parse("val: !!com.foo.Bar 123\n"));
        assertTrue(e.getMessage().contains("YAML inválido"), e.getMessage());
        assertTrue(e.getMessage().contains("com.foo.Bar"), "debe citar el tag: " + e.getMessage());
    }

    // ------------------------------------------------------------------
    // Límites (requirement «Límites de la herramienta yaml», design D3)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("límite de entrada: documento por 'yaml' sobre 512 KB → isError con el máximo")
    void limiteEntradaTextoSobre512KB() {
        String e = "x".repeat(524_285); // 3 ("a: ") + 524285 + 1 ("\n") = 524289 > 524288
        var ex = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "parse", "yaml", "a: " + e + "\n")));
        assertTrue(ex.getMessage().contains("512 KB"), ex.getMessage());
        assertTrue(ex.getMessage().contains("524288"), ex.getMessage());
    }

    @Test
    @DisplayName("límite de entrada: documento por 'file' sobre 512 KB → isError con el máximo")
    void limiteEntradaFicheroSobre512KB() throws Exception {
        Path f = tmp.resolve("grande.yaml");
        Files.writeString(f, "a: " + "x".repeat(524_285) + "\n");
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "parse", "file", f.toString())));
        assertTrue(e.getMessage().contains("512 KB"), e.getMessage());
        assertTrue(e.getMessage().contains("524288"), e.getMessage());
    }

    @Test
    @DisplayName("format: salida sobre 100 000 caracteres → acotada con aviso del límite")
    void formatSalidaTruncada() {
        String out = format("k: " + "x".repeat(150_000) + "\n");
        assertTrue(out.contains("(salida truncada a 100000 caracteres — límite alcanzado)"),
            "aviso de truncamiento: " + out.length());
        assertTrue(out.length() < 101_000, "la salida debe estar acotada: " + out.length());
    }
}
