package com.example.mcp.tools;

import com.example.mcp.Tool;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.ValidatorHandler;

import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;

/**
 * Herramienta XML (spec xml), sobre javax.xml del JDK (sin dependencias):
 *   parse    — verificar bien formado + vista formateada
 *   format   — alias de parse
 *   xpath    — evaluar expresión XPath 1.0 (textos o nodos serializados)
 *   validate — validar contra un XSD local, listando errores con línea
 *
 * Salidas acotadas a 100 000 caracteres.
 */
public class XmlTool implements Tool {

    private static final int MAX_OUTPUT = 100_000;

    @Override
    public String name() { return "xml"; }

    @Override
    public String description() {
        return "XML: formatear (parse, format), consultar con XPath 1.0 (xpath) y validar contra " +
               "un XSD local (validate). Parámetro 'action' requerido.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", new LinkedHashMap<>(Map.of(
                "action",  Map.of("type", "string", "enum", List.of("parse", "format", "xpath", "validate"),
                                  "description", "Operación a realizar"),
                "xml",     Map.of("type", "string", "description", "Texto XML (alternativa a 'path')"),
                "path",    Map.of("type", "string", "description", "Ruta a un fichero XML"),
                "expr",    Map.of("type", "string", "description", "Expresión XPath 1.0 (xpath)"),
                "xsd",     Map.of("type", "string", "description", "Ruta al fichero XSD (validate)")
            )),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        return switch (action) {
            case "parse"    -> formatXml(args);
            case "format"   -> formatXml(args);
            case "xpath"    -> xpath(args);
            case "validate" -> validate(args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Acciones
    // -------------------------------------------------------------------------

    private String formatXml(Map<String, Object> args) {
        Document doc = parseDocument(source(args));
        String pretty;
        try {
            var transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            var sw = new StringWriter();
            transformer.transform(new DOMSource(doc), new StreamResult(sw));
            pretty = sw.toString();
        } catch (Exception e) {
            throw new IllegalArgumentException("Error formateando el XML: " + e.getMessage());
        }
        return truncate(pretty);
    }

    private String xpath(Map<String, Object> args) {
        String expr = req(args, "expr");
        Document doc = parseDocument(source(args));

        XPath xpath = XPathFactory.newInstance().newXPath();
        try {
            xpath.compile(expr); // validación de sintaxis
        } catch (XPathExpressionException e) {
            throw new IllegalArgumentException("XPath inválida: " + e.getMessage());
        }

        List<String> out;
        try {
            var nodes = (NodeList) xpath.evaluate(expr, doc, XPathConstants.NODESET);
            out = new ArrayList<>();
            for (int i = 0; i < nodes.getLength(); i++) {
                Node n = nodes.item(i);
                if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE) {
                    out.add(n.getNodeValue());
                } else {
                    out.add(serialize(n));
                }
            }
        } catch (XPathExpressionException e) {
            throw new IllegalArgumentException("Error al evaluar la XPath: " + e.getMessage());
        }

        if (out.isEmpty()) return "Sin coincidencias para '" + expr + "'";
        return truncate(String.join("\n", out));
    }

    private String validate(Map<String, Object> args) {
        String xmlText = source(args);
        Path xsdPath = Path.of(req(args, "xsd"));
        if (!Files.exists(xsdPath))
            throw new IllegalArgumentException("El esquema XSD no existe: " + xsdPath);

        try {
            SchemaFactory sf = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            Schema schema = sf.newSchema(xsdPath.toFile());
            ValidatorHandler handler = schema.newValidatorHandler();

            var errors = new ArrayList<String>();
            handler.setErrorHandler(new DefaultHandler() {
                @Override public void error(SAXParseException e) {
                    errors.add("línea " + e.getLineNumber() + ", col " + e.getColumnNumber() + ": " + e.getMessage());
                }
                @Override public void fatalError(SAXParseException e) {
                    errors.add("línea " + e.getLineNumber() + ", col " + e.getColumnNumber() + ": " + e.getMessage());
                    throw new RuntimeException("Error fatal de validación", e);
                }
            });

            var factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            XMLReader reader = factory.newSAXParser().getXMLReader();
            reader.setContentHandler(handler);
            reader.parse(new InputSource(new StringReader(xmlText)));

            if (!errors.isEmpty())
                throw new IllegalArgumentException("El documento no cumple el XSD:\n" + String.join("\n", errors));
            return "Validación exitosa: el documento cumple el XSD " + xsdPath;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (SAXException e) {
            if (e instanceof SAXParseException spe)
                throw new IllegalArgumentException("El documento no cumple el XSD: línea " +
                    spe.getLineNumber() + ", col " + spe.getColumnNumber() + ": " + spe.getMessage());
            throw new IllegalArgumentException("Error de validación: " + e.getMessage());
        } catch (IOException e) {
            throw new IllegalArgumentException("Error leyendo el esquema XSD: " + e.getMessage());
        } catch (Exception e) {
            if (e.getCause() instanceof SAXParseException spe)
                throw new IllegalArgumentException("El documento no cumple el XSD: línea " +
                    spe.getLineNumber() + ", col " + spe.getColumnNumber() + ": " + spe.getMessage());
            throw new IllegalArgumentException("Error de validación: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String source(Map<String, Object> args) {
        if (args.get("path") != null) {
            Path p = Path.of(req(args, "path"));
            if (!Files.exists(p)) throw new IllegalArgumentException("El fichero XML no existe: " + p);
            try {
                return Files.readString(p, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new IllegalArgumentException("No se pudo leer " + p + ": " + e.getMessage());
            }
        }
        return req(args, "xml");
    }

    private Document parseDocument(String xmlText) {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            try {
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            } catch (Exception ignored) { }
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override
                public void error(SAXParseException e) throws SAXException {
                    throw e;
                }
                @Override
                public void fatalError(SAXParseException e) throws SAXException {
                    throw e;
                }
            });
            return builder.parse(new InputSource(new StringReader(xmlText)));
        } catch (SAXException e) {
            if (e instanceof SAXParseException spe)
                throw new IllegalArgumentException("XML mal formado (línea " + spe.getLineNumber() +
                    ", col " + spe.getColumnNumber() + "): " + spe.getMessage());
            throw new IllegalArgumentException("XML mal formado: " + e.getMessage());
        } catch (ParserConfigurationException e) {
            throw new IllegalArgumentException("Error de configuración del parser XML: " + e.getMessage());
        } catch (IOException e) {
            throw new IllegalArgumentException("Error leyendo el XML: " + e.getMessage());
        }
    }

    private String serialize(Node node) {
        try {
            var sw = new StringWriter();
            TransformerFactory.newInstance().newTransformer()
                .transform(new DOMSource(node), new StreamResult(sw));
            return sw.toString();
        } catch (Exception e) {
            return node.toString();
        }
    }

    private static String truncate(String s) {
        if (s.length() <= MAX_OUTPUT) return s;
        return s.substring(0, MAX_OUTPUT) +
            "\n\n(salida truncada a " + MAX_OUTPUT + " caracteres — límite alcanzado)";
    }

    private static String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el argumento '" + key + "'");
        return v.toString();
    }
}
