package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta markdown (spec markdown). Tests de caracterización con fixture
 * .md sintético. Captura los quirks Q-02 (tablas literales en to_text) y
 * Q-03 (anclas sin acentos en extract_toc/to_html).
 */
class MarkdownToolTest {

    private final MarkdownTool tool = new MarkdownTool();

    @TempDir
    Path tmp;

    private static Map<String, Object> args(Object... kv) {
        var m = new HashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Fixture sintético con headings acentuados, tabla, lista, cita, código y enlaces. */
    private static final String MD = """
            # Título Principal

            Párrafo de introducción con **negrita**, *cursiva* y `codigo inline`.

            ## Sección Acentuada

            - item uno
            - item dos

            ### Subsección Extra

            | col1 | col2 |
            | ---- | ---- |
            | a    | b    |

            [enlace](https://example.com/a) y ![imagen](https://example.com/i.png) y <https://example.com/u>

            > una cita

            ```java
            int x = 1;
            ```
            """;

    @Test
    @DisplayName("to_html: documento HTML completo con título propio")
    void toHtmlCompleto() {
        String out = tool.execute(args("action", "to_html", "content", MD, "title", "Doc HTML"));
        assertTrue(out.contains("<!DOCTYPE html>"), out);
        assertTrue(out.contains("<title>Doc HTML</title>"), out);
        assertTrue(out.contains("<h1 id=\"t-tulo-principal\">Título Principal</h1>"), out);
        assertTrue(out.contains("<strong>negrita</strong>"), out);
        assertTrue(out.contains("<em>cursiva</em>"), out);
        assertTrue(out.contains("<code>codigo inline</code>"), out);
        assertTrue(out.contains("<pre><code class=\"language-java\">int x = 1;</code></pre>"), out);
        assertTrue(out.contains("<ul>"), out);
        assertTrue(out.contains("<li>item uno</li>"), out);
        assertTrue(out.contains("<blockquote>"), out);
        assertTrue(out.contains("<a href=\"https://example.com/a\">enlace</a>"), out);
        assertTrue(out.contains("<img src=\"https://example.com/i.png\" alt=\"imagen\">"), out);
    }

    @Test
    @DisplayName("to_html + Q-03: anclas de headings sin acentos (#t-tulo-principal, #secci-n-acentuada)")
    void toHtmlAnclasSinAcentos() {
        String out = tool.execute(args("action", "to_html", "content", MD));
        assertTrue(out.contains("id=\"t-tulo-principal\""), "Q-03: acento eliminado del ancla: " + out);
        assertTrue(out.contains("id=\"secci-n-acentuada\""), "Q-03: " + out);
        assertTrue(out.contains("id=\"subsecci-n-extra\""), "Q-03: " + out);
        assertFalse(out.contains("id=\"título-principal\""), "el ancla no conserva el acento");
    }

    @Test
    @DisplayName("to_text: strips de sintaxis, bloques [código], bullets •")
    void toTextBásico() {
        String out = tool.execute(args("action", "to_text", "content", MD));
        assertTrue(out.contains("Párrafo de introducción con negrita, cursiva y codigo inline."), out);
        assertFalse(out.contains("**"), "sin negrita residual: " + out);
        assertFalse(out.contains("*cursiva*"), out);
        assertTrue(out.contains("[código]"), out);
        assertTrue(out.contains("• item uno"), out);
        assertTrue(out.contains("una cita"), out);
        assertFalse(out.lines().anyMatch(l -> l.startsWith("#")), "headings sin marcadores #: " + out);
        assertTrue(out.contains("enlace"), out);
        assertTrue(out.contains("imagen"), out);
    }

    @Test
    @DisplayName("to_text + Q-02: la sintaxis de tablas queda literal")
    void toTextTablasLiterales() {
        String out = tool.execute(args("action", "to_text", "content", MD));
        assertTrue(out.contains("| col1 | col2 |"), "Q-02: cabecera de tabla literal: " + out);
        assertTrue(out.contains("| a    | b    |"), "Q-02: fila de tabla literal: " + out);
        assertTrue(out.contains("| ---- | ---- |"), "Q-02: separador literal: " + out);
    }

    @Test
    @DisplayName("extract_toc + Q-03: sangría por nivel y anclas sin acentos")
    void extractTocAnclas() {
        String out = tool.execute(args("action", "extract_toc", "content", MD));
        assertTrue(out.contains("- [Título Principal](#t-tulo-principal)"), out);
        assertTrue(out.contains("  - [Sección Acentuada](#secci-n-acentuada)"), "Q-03: " + out);
        assertTrue(out.contains("    - [Subsección Extra](#subsecci-n-extra)"), "Q-03: " + out);
    }

    @Test
    @DisplayName("extract_toc: sin headings → mensaje")
    void extractTocSinHeadings() {
        String out = tool.execute(args("action", "extract_toc", "content", "solo texto plano"));
        assertTrue(out.contains("Sin headings en el documento."), out);
    }

    @Test
    @DisplayName("extract_links: LINK, IMG y URL autolink")
    void extractLinks() {
        String out = tool.execute(args("action", "extract_links", "content", MD));
        assertTrue(out.contains("3 enlace(s):"), out);
        assertTrue(out.contains("LINK"), out);
        assertTrue(out.contains("IMG"), out);
        assertTrue(out.contains("URL"), out);
        assertTrue(out.contains("https://example.com/a"), out);
        assertTrue(out.contains("https://example.com/i.png"), out);
        assertTrue(out.contains("https://example.com/u"), out);
    }

    @Test
    @DisplayName("extract_links: sin enlaces → mensaje")
    void extractLinksVacio() {
        String out = tool.execute(args("action", "extract_links", "content", "texto sin enlaces"));
        assertTrue(out.contains("Sin enlaces en el documento."), out);
    }

    @Test
    @DisplayName("summary: estadísticas y primer párrafo")
    void summary() {
        String out = tool.execute(args("action", "summary", "content", MD));
        assertTrue(out.contains("Palabras:"), out);
        assertTrue(out.contains("Líneas:"), out);
        assertTrue(out.contains("Headings:"), out);
        assertTrue(out.contains("Bloques código:"), out);
        assertTrue(out.contains("Enlaces:"), out);
        assertTrue(out.contains("Primer párrafo:"), out);
        assertTrue(out.contains("Párrafo de introducción con negrita, cursiva y codigo inline."), out);
    }

    @Test
    @DisplayName("path: lee el contenido desde fichero .md")
    void pathFichero() throws IOException {
        Path f = tmp.resolve("doc.md");
        Files.writeString(f, MD);
        String out = tool.execute(args("action", "extract_toc", "path", f.toString()));
        assertTrue(out.contains("#t-tulo-principal"), out);
    }

    @Test
    @DisplayName("path inexistente → error de lectura")
    void pathNoExiste() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> tool.execute(args("action", "to_text", "path", tmp.resolve("no_existe.md").toString())));
        assertTrue(e.getMessage().contains("Error leyendo fichero"), e.getMessage());
    }

    @Test
    @DisplayName("sin content ni path → IllegalArgumentException")
    void sinContenido() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "to_text")));
        assertTrue(e.getMessage().contains("Se necesita 'content' o 'path'"), e.getMessage());
    }

    @Test
    @DisplayName("acción desconocida → IllegalArgumentException")
    void accionDesconocida() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> tool.execute(args("action", "otro", "content", "x")));
        assertTrue(e.getMessage().contains("Acción desconocida"), e.getMessage());
    }
}