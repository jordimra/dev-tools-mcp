package com.example.mcp.markdown;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Modelo y parser Markdown→PDF (change add-markdown-to-pdf, DEC-M6).
 */
class MarkdownPdfModelTest {

    private static List<MarkdownBlock> parse(String md) {
        return MarkdownBlockParser.parse(md);
    }

    private static List<MarkdownSpan> inline(String text) {
        return MarkdownBlockParser.inline(text);
    }

    @Test
    @DisplayName("headings h1–h6 con nivel y texto")
    void headings() {
        for (int level = 1; level <= 6; level++) {
            var blocks = parse("#".repeat(level) + " Título");
            assertEquals(1, blocks.size());
            var h = assertInstanceOf(MarkdownBlock.Heading.class, blocks.get(0));
            assertEquals(level, h.nivel());
            assertEquals("Título", h.spans().get(0).text());
            assertTrue(!h.spans().get(0).bold(), "el texto del heading no va bold por sí mismo");
        }
    }

    @Test
    @DisplayName("párrafo: bold, italic, mono y combinaciones")
    void parrafoInline() {
        var blocks = parse("texto **negrita** *cursiva* `mono` **_ambos_**");
        var p = assertInstanceOf(MarkdownBlock.Parrafo.class, blocks.get(0));
        List<MarkdownSpan> spans = p.lineas().get(0);
        assertEquals(8, spans.size());
        assertEquals("texto ", spans.get(0).text());
        assertEquals("negrita", spans.get(1).text());
        assertTrue(spans.get(1).bold());
        assertEquals("cursiva", spans.get(3).text());
        assertTrue(spans.get(3).italic());
        assertEquals("mono", spans.get(5).text());
        assertTrue(spans.get(5).mono());
        assertEquals("ambos", spans.get(7).text());
        assertTrue(spans.get(7).bold());
        assertTrue(spans.get(7).italic());
    }

    @Test
    @DisplayName("código inline no procesa la sintaxis de su interior")
    void codigoInlineNoProcesaInterior() {
        List<MarkdownSpan> spans = inline("`a **b** c`");
        assertEquals(1, spans.size());
        assertEquals("a **b** c", spans.get(0).text());
        assertTrue(spans.get(0).mono());
    }

    @Test
    @DisplayName("lista no ordenada con continuaciones y estilo inline")
    void listaNoOrdenada() {
        var blocks = parse("- **a** b\n- c\n  continuo");
        var l = assertInstanceOf(MarkdownBlock.Lista.class, blocks.get(0));
        assertTrue(!l.ordenada());
        assertEquals(2, l.items().size());
        assertEquals("a", l.items().get(0).get(0).text());
        assertTrue(l.items().get(0).get(0).bold());
        assertEquals(" b", l.items().get(0).get(1).text());
        assertEquals("c continuo", l.items().get(1).get(0).text());
    }

    @Test
    @DisplayName("lista ordenada")
    void listaOrdenada() {
        var blocks = parse("1. uno\n2. dos");
        var l = assertInstanceOf(MarkdownBlock.Lista.class, blocks.get(0));
        assertTrue(l.ordenada());
        assertEquals("uno", l.items().get(0).get(0).text());
        assertEquals("dos", l.items().get(1).get(0).text());
    }

    @Test
    @DisplayName("cita: líneas con estilo inline")
    void cita() {
        var blocks = parse("> hola\n> **mundo**");
        var c = assertInstanceOf(MarkdownBlock.Cita.class, blocks.get(0));
        assertEquals(2, c.lineas().size());
        assertEquals("hola", c.lineas().get(0).get(0).text());
        assertEquals("mundo", c.lineas().get(1).get(0).text());
        assertTrue(c.lineas().get(1).get(0).italic() == false); // la cursiva es del render
        assertTrue(c.lineas().get(1).get(0).bold());
    }

    @Test
    @DisplayName("tabla: cabecera y filas, separador excluido")
    void tabla() {
        var blocks = parse("| h1 | h2 |\n| --- | --- |\n| a  | b  |");
        var t = assertInstanceOf(MarkdownBlock.Tabla.class, blocks.get(0));
        assertEquals(List.of("h1", "h2"), t.cabecera());
        assertEquals(List.of(List.of("a", "b")), t.filas());
    }

    @Test
    @DisplayName("hr en sus tres variantes")
    void hr() {
        assertTrue(parse("---").get(0) instanceof MarkdownBlock.Hr);
        assertTrue(parse("***").get(0) instanceof MarkdownBlock.Hr);
        assertTrue(parse("___").get(0) instanceof MarkdownBlock.Hr);
    }

    @Test
    @DisplayName("bloque de código con fence ``` (contenido literal)")
    void bloqueCodigoBackticks() {
        var blocks = parse("```java\nint x = 1;\n```");
        var c = assertInstanceOf(MarkdownBlock.Codigo.class, blocks.get(0));
        assertEquals("int x = 1;", c.contenido());
    }

    @Test
    @DisplayName("bloque de código con fence ~~~ y fence sin cerrar")
    void bloqueCodigoTildesYSinCerrar() {
        assertEquals("a", assertInstanceOf(MarkdownBlock.Codigo.class, parse("~~~\na\n~~~").get(0)).contenido());
        assertEquals("a\nb", assertInstanceOf(MarkdownBlock.Codigo.class, parse("```\na\nb").get(0)).contenido());
    }

    @Test
    @DisplayName("enlace → texto; imagen → alt")
    void enlaceEImagen() {
        assertEquals("enlace", inline("[enlace](https://example.com/a)").get(0).text());
        assertEquals("alt texto", inline("![alt texto](https://example.com/i.png)").get(0).text());
        // ![sin alt]
        assertTrue(inline("![](https://example.com/i.png)").isEmpty());
    }

    @Test
    @DisplayName("documento vacío o con solo espacios → sin bloques")
    void documentoVacio() {
        assertTrue(parse("").isEmpty());
        assertTrue(parse("   \n  \n ").isEmpty());
    }

    @Test
    @DisplayName("documento mixto: bloques en orden fuente")
    void documentoMixto() {
        var blocks = parse("# Título\n\npárrafo\n\n- item\n\n```python\ncode\n```\n\n> cita\n\n---\n\n| a | b |\n| - | - |\n| 1 | 2 |");
        assertEquals(7, blocks.size());
        assertTrue(blocks.get(0) instanceof MarkdownBlock.Heading);
        assertTrue(blocks.get(1) instanceof MarkdownBlock.Parrafo);
        assertTrue(blocks.get(2) instanceof MarkdownBlock.Lista);
        assertTrue(blocks.get(3) instanceof MarkdownBlock.Codigo);
        assertTrue(blocks.get(4) instanceof MarkdownBlock.Cita);
        assertTrue(blocks.get(5) instanceof MarkdownBlock.Hr);
        assertTrue(blocks.get(6) instanceof MarkdownBlock.Tabla);
    }
}
