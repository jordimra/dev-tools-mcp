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
 * Herramienta xml (spec xml): formateo, XPath 1.0 y validación XSD.
 * Fixtures sintéticos en @TempDir.
 */
class XmlToolTest {

    private final XmlTool tool = new XmlTool();

    @TempDir
    Path tmp;

    private static final String DOC =
        "<?xml version=\"1.0\"?>\n" +
        "<cat>\n" +
        "  <producto><nombre>Teclado</nombre><precio>25.5</precio></producto>\n" +
        "  <producto><nombre>Ratón</nombre><precio>19.9</precio></producto>\n" +
        "</cat>";

    private Path xsdFile() throws IOException {
        Path f = tmp.resolve("cat.xsd");
        Files.writeString(f,
            "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\">\n" +
            "  <xs:element name=\"cat\">\n" +
            "    <xs:complexType>\n" +
            "      <xs:sequence>\n" +
            "        <xs:element name=\"producto\" maxOccurs=\"unbounded\">\n" +
            "          <xs:complexType>\n" +
            "            <xs:sequence>\n" +
            "              <xs:element name=\"nombre\" type=\"xs:string\"/>\n" +
            "              <xs:element name=\"precio\" type=\"xs:decimal\"/>\n" +
            "            </xs:sequence>\n" +
            "          </xs:complexType>\n" +
            "        </xs:element>\n" +
            "      </xs:sequence>\n" +
            "    </xs:complexType>\n" +
            "  </xs:element>\n" +
            "</xs:schema>");
        return f;
    }

    @Test
    @DisplayName("format: documento indentado")
    void formatIndented() {
        String out = tool.execute(Map.of("action", "format", "xml", DOC));
        assertTrue(out.contains("<producto>"), out);
        assertTrue(out.contains("\n  <producto>"), "debe estar indentado: " + out);
    }

    @Test
    @DisplayName("parse: de fichero")
    void parseFromFile() throws IOException {
        Path f = tmp.resolve("doc.xml");
        Files.writeString(f, "<a><b>1</b></a>");
        String out = tool.execute(Map.of("action", "parse", "path", f.toString()));
        assertTrue(out.contains("<b>1</b>"), out);
    }

    @Test
    @DisplayName("XML mal formado → error con línea")
    void malformed() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "format", "xml", "<a><b>1</a>")));
        assertTrue(e.getMessage().contains("mal formado"), e.getMessage());
        assertTrue(e.getMessage().contains("línea"), e.getMessage());
    }

    @Test
    @DisplayName("xpath: //producto/precio devuelve los textos")
    void xpathQuery() {
        String out = tool.execute(Map.of("action", "xpath", "xml", DOC, "expr", "//producto/precio"));
        assertTrue(out.contains("25.5"), out);
        assertTrue(out.contains("19.9"), out);
    }

    @Test
    @DisplayName("xpath: nodo serializado")
    void xpathNode() {
        String out = tool.execute(Map.of("action", "xpath", "xml", DOC, "expr", "//producto[1]"));
        assertTrue(out.contains("Teclado"), out);
        assertTrue(out.contains("<nombre>"), out);
    }

    @Test
    @DisplayName("xpath: expresión inválida → error")
    void xpathInvalid() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "xpath", "xml", DOC, "expr", "//[[[ ")));
        assertTrue(e.getMessage().contains("XPath"), e.getMessage());
    }

    @Test
    @DisplayName("validate: documento válido contra XSD")
    void validateOk() throws IOException {
        Path xsd = xsdFile();
        String out = tool.execute(Map.of(
            "action", "validate", "xml", DOC, "xsd", xsd.toString()));
        assertTrue(out.contains("Validación exitosa"), out);
    }

    @Test
    @DisplayName("validate: documento inválido → errores con línea")
    void validateFails() throws IOException {
        Path xsd = xsdFile();
        String bad = "<cat><producto><nombre>Teclado</nombre></producto></cat>";

        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of("action", "validate", "xml", bad, "xsd", xsd.toString())));
        assertTrue(e.getMessage().contains("XSD"), e.getMessage());
        assertTrue(e.getMessage().contains("línea"), e.getMessage());
    }

    @Test
    @DisplayName("validate: XSD inexistente → error con la ruta")
    void xsdMissing() {
        var e = assertThrows(IllegalArgumentException.class,
            () -> tool.execute(Map.of(
                "action", "validate", "xml", DOC, "xsd", tmp.resolve("no.xsd").toString())));
        assertTrue(e.getMessage().contains("no.xsd"), e.getMessage());
    }
}
