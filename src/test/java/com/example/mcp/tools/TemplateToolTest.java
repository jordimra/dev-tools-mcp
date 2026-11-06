package com.example.mcp.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta template (spec template): subconjunto Mustache propio.
 */
class TemplateToolTest {

    private final TemplateTool tool = new TemplateTool();

    private String render(String template, Object data) {
        var args = new java.util.LinkedHashMap<String, Object>();
        args.put("action", "render");
        args.put("template", template);
        if (data != null) args.put("data", data);
        return tool.execute(args);
    }

    @Test
    @DisplayName("sustitución simple: Hola {{nombre}}")
    void simpleSubstitution() {
        assertEquals("Hola Ana", render("Hola {{nombre}}", "{\"nombre\":\"Ana\"}"));
    }

    @Test
    @DisplayName("escape HTML por defecto y cruda con &")
    void htmlEscape() {
        assertEquals("&lt;b&gt;", render("{{msg}}", "{\"msg\":\"<b>\"}"));
        assertEquals("<b>", render("{{&msg}}", "{\"msg\":\"<b>\"}"));
    }

    @Test
    @DisplayName("variable desconocida → cadena vacía (no error)")
    void unknownVariable() {
        assertEquals("xy", render("x{{nope}}y", "{}"));
        assertEquals("x", render("x{{nope}}", null));
    }

    @Test
    @DisplayName("propiedades anidadas con puntos")
    void nestedProperties() {
        assertEquals("Madrid", render("{{ciudad.nombre}}", "{\"ciudad\":{\"nombre\":\"Madrid\"}}"));
        assertEquals("1ª", render("{{lista.0}}", "{\"lista\":[\"1ª\",\"2ª\"]}"));
    }

    @Test
    @DisplayName("sección: iteración de array con {{.}}")
    void arrayIteration() {
        assertEquals("- a- b", render("{{#items}}- {{.}}{{/items}}", "{\"items\":[\"a\",\"b\"]}"));
    }

    @Test
    @DisplayName("sección: {{index}} da la posición")
    void indexVariable() {
        assertEquals("0:a;1:b;", render("{{#items}}{{index}}:{{.}};{{/items}}", "{\"items\":[\"a\",\"b\"]}"));
    }

    @Test
    @DisplayName("sección: lista de objetos con propiedades")
    void objectListSection() {
        String data = "{\"items\":[{\"nombre\":\"Ana\",\"ciudad\":\"Madrid\"},{\"nombre\":\"Luis\",\"ciudad\":\"Sevilla\"}]}";
        assertEquals("Ana en Madrid;Luis en Sevilla;",
            render("{{#items}}{{nombre}} en {{ciudad}};{{/items}}", data));
    }

    @Test
    @DisplayName("sección inversa: se renderiza si no existe el valor")
    void invertedMissing() {
        assertEquals("vacío", render("{{^items}}vacío{{/items}}", "{}"));
    }

    @Test
    @DisplayName("sección inversa: no se renderiza si hay valor")
    void invertedWithValue() {
        assertEquals("", render("{{^items}}vacío{{/items}}", "{\"items\":[\"a\"]}"));
    }

    @Test
    @DisplayName("sección inversa: lista vacía y false → se renderiza")
    void invertedEmptyAndFalse() {
        assertEquals("[sin]", render("[{{^items}}sin{{/items}}]", "{\"items\":[]}"));
        assertEquals("[no]", render("[{{^ok}}no{{/ok}}]", "{\"ok\":false}"));
    }

    @Test
    @DisplayName("sección no inversa: lista vacía no renderiza el cuerpo")
    void emptyListSection() {
        assertEquals("[]", render("[{{#items}}x{{/items}}]", "{\"items\":[]}"));
    }

    @Test
    @DisplayName("secciones anidadas: la interna se renderiza si su valor existe")
    void nestedSections() {
        String data = "{\"a\":{\"b\":\"x\"}}";
        assertEquals("Y", render("{{#a}}{{#b}}Y{{^b}}X{{/b}}{{/b}}{{/a}}", data));
    }

    @Test
    @DisplayName("sección sin cerrar → error indicando la sección")
    void unclosedSection() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> render("{{#x}}hola", "{}"));
        assertTrue(e.getMessage().contains("'x'"), e.getMessage());
        assertTrue(e.getMessage().contains("sin cerrar"), e.getMessage());
    }

    @Test
    @DisplayName("cierre de sección sin apertura → error")
    void closeWithoutOpen() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> render("hola{{/x}}", "{}"));
        assertTrue(e.getMessage().contains("/x"), e.getMessage());
    }

    @Test
    @DisplayName("cierre incorrecto de sección → error")
    void wrongClose() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> render("{{#a}}x{{/b}}", "{}"));
        assertTrue(e.getMessage().contains("a"), e.getMessage());
        assertTrue(e.getMessage().contains("b"), e.getMessage());
    }

    @Test
    @DisplayName("partial / lambda → error de subconjunto")
    void unsupportedTags() {
        var e1 = assertThrows(IllegalArgumentException.class, () -> render("{{>parcial}}", "{}"));
        assertTrue(e1.getMessage().contains("no soportada"), e1.getMessage());
        var e2 = assertThrows(IllegalArgumentException.class, () -> render("{{*fn}}", "{}"));
        assertTrue(e2.getMessage().contains("no soportada"), e2.getMessage());
    }

    @Test
    @DisplayName("tag sin cerrar → error")
    void unclosedTag() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> render("hola {{nombre", "{}"));
        assertTrue(e.getMessage().contains("sin cerrar"), e.getMessage());
    }

    @Test
    @DisplayName("data no JSON → error de JSON")
    void invalidData() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> render("{{x}}", "{no json}"));
        assertTrue(e.getMessage().contains("JSON"), e.getMessage());
    }

    @Test
    @DisplayName("data como objeto (cliente que no serializa) → funciona")
    void dataAsObject() {
        assertEquals("Ana", render("{{nombre}}", (Object) Map.of("nombre", "Ana")));
        assertEquals("ab", render("{{#items}}{{.}}{{/items}}", (Object) Map.of("items", List.of("a", "b"))));
    }
}
