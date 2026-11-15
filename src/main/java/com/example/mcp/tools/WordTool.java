package com.example.mcp.tools;

import com.example.mcp.Tool;

import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;

import java.io.*;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/**
 * Herramienta MCP para leer y manipular documentos Word (.docx y .doc).
 *
 * <p>Dependencias Maven (repositorio empresarial):
 * <pre>{@code
 * <!-- Apache POI para .docx (OOXML) -->
 * <dependency>
 *   <groupId>org.apache.poi</groupId>
 *   <artifactId>poi-ooxml</artifactId>
 *   <version>5.3.0</version>
 * </dependency>
 * <!-- Apache POI base + scratchpad para .doc (HWPF) -->
 * <dependency>
 *   <groupId>org.apache.poi</groupId>
 *   <artifactId>poi-scratchpad</artifactId>
 *   <version>5.3.0</version>
 * </dependency>
 * <dependency>
 *   <groupId>org.apache.poi</groupId>
 *   <artifactId>poi</artifactId>
 *   <version>5.3.0</version>
 * </dependency>
 * }</pre>
 *
 * <p>Operaciones disponibles (campo "action"):
 * <ul>
 *   <li>{@code extract_text}  — extrae el texto completo del documento</li>
 *   <li>{@code info}          — metadatos (título, autor, páginas estimadas, fechas)</li>
 *   <li>{@code list_sections} — lista párrafos con su estilo (Heading1, Normal…)</li>
 *   <li>{@code read_tables}   — extrae todas las tablas como texto formateado</li>
 *   <li>{@code search}        — busca texto (literal o regex) con contexto</li>
 *   <li>{@code replace_text}  — reemplaza todas las ocurrencias de un texto y guarda</li>
 *   <li>{@code append_text}   — añade párrafos al final del documento y guarda</li>
 *   <li>{@code create}        — crea un documento .docx nuevo (título opcional + párrafos)</li>
 * </ul>
 *
 * <p>Nota: las operaciones de escritura ({@code create}, {@code replace_text},
 * {@code append_text}) solo funcionan con .docx. Los ficheros .doc son de solo
 * lectura en esta implementación.
 */
public class WordTool implements Tool {

    private static final int MAX_CHARS_DEFAULT = 100_000;
    private static final int MAX_SEARCH_HITS   = 200;
    private static final int CONTEXT_CHARS     = 80;

    @Override
    public String name() { return "word"; }

    @Override
    public String description() {
        return "Lee y manipula documentos Word (.docx y .doc): extrae texto, obtiene " +
               "metadatos, lista secciones, lee tablas, busca texto, reemplaza texto, " +
               "añade párrafos y crea documentos .docx nuevos. Parámetro 'action': " +
               "extract_text | info | list_sections | read_tables | search | " +
               "replace_text | append_text | create. Para create: 'path' (.docx nuevo), " +
               "'paragraphs' (lista de textos) y opcionales 'title', 'style' y 'overwrite'.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("action", Map.of(
            "type", "string",
            "enum", List.of("extract_text","info","list_sections","read_tables",
                            "search","replace_text","append_text","create"),
            "description", "Operación a realizar"
        ));
        props.put("path", Map.of(
            "type", "string",
            "description", "Ruta al fichero Word (requerido)"
        ));
        props.put("max_chars", Map.of(
            "type", "integer",
            "description", "Límite de caracteres en la salida de extract_text (por defecto " + MAX_CHARS_DEFAULT + ")"
        ));
        props.put("pattern", Map.of(
            "type", "string",
            "description", "Texto o expresión regular a buscar (para search)"
        ));
        props.put("regex", Map.of(
            "type", "boolean",
            "description", "Tratar 'pattern' como expresión regular (por defecto false)"
        ));
        props.put("old_text", Map.of(
            "type", "string",
            "description", "Texto a reemplazar (para replace_text)"
        ));
        props.put("new_text", Map.of(
            "type", "string",
            "description", "Texto de sustitución (para replace_text)"
        ));
        props.put("paragraphs", Map.of(
            "type", "array",
            "items", Map.of("type", "string"),
            "description", "Lista de párrafos de texto (para create y append_text)"
        ));
        props.put("style", Map.of(
            "type", "string",
            "description", "Estilo de los párrafos (ej. 'Heading1', 'Normal'). Por defecto 'Normal' " +
                           "(para create y append_text)"
        ));
        props.put("title", Map.of(
            "type", "string",
            "description", "Título del documento (para create; se añade como encabezado)"
        ));
        props.put("overwrite", Map.of(
            "type", "boolean",
            "description", "Permitir reemplazar si el fichero ya existe (para create, por defecto false)"
        ));

        return Map.of(
            "type", "object",
            "properties", props,
            "required", List.of("action", "path")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        String path   = req(args, "path");

        File file = new File(path);

        boolean isDocx = path.toLowerCase().endsWith(".docx");
        boolean isDoc  = path.toLowerCase().endsWith(".doc");

        if (!isDocx && !isDoc)
            throw new IllegalArgumentException(
                "Formato no soportado. Se esperaba .docx o .doc: " + file.getName());

        // Crear documento nuevo: el fichero no debe existir (salvo overwrite)
        if (action.equals("create")) {
            if (!isDocx)
                throw new UnsupportedOperationException(
                    "La creación de documentos solo está soportada para .docx.");
            if (file.exists() && !bool(args, "overwrite", false))
                throw new RuntimeException("El fichero ya existe: " + file.getAbsolutePath() +
                                          ". Usa 'overwrite': true para reemplazarlo.");
            return createDocx(file, args);
        }

        if (!file.exists())  throw new RuntimeException("No existe el fichero: " + path);
        if (!file.isFile())  throw new RuntimeException("No es un fichero: " + path);

        // Operaciones de escritura solo para .docx
        if ((action.equals("replace_text") || action.equals("append_text")) && !isDocx)
            throw new UnsupportedOperationException(
                "Las operaciones de escritura solo están soportadas para .docx. " +
                "El fichero .doc es de solo lectura.");

        return switch (action) {
            case "extract_text"  -> isDocx ? extractTextDocx(file, args) : extractTextDoc(file, args);
            case "info"          -> isDocx ? infoDocx(file) : infoDoc(file);
            case "list_sections" -> isDocx ? listSectionsDocx(file) : listSectionsDoc(file);
            case "read_tables"   -> isDocx ? readTablesDocx(file)
                                           : "(Las tablas en .doc requieren poi-scratchpad con soporte completo HWPF)";
            case "search"        -> isDocx ? searchDocx(file, args) : searchDoc(file, args);
            case "replace_text"  -> replaceTextDocx(file, args);
            case "append_text"   -> appendTextDocx(file, args);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // =========================================================================
    // extract_text
    // =========================================================================

    private String extractTextDocx(File file, Map<String, Object> args) {
        int maxChars = num(args, "max_chars", MAX_CHARS_DEFAULT);
        try (XWPFDocument doc = openDocx(file)) {
            XWPFWordExtractor extractor = new XWPFWordExtractor(doc);
            String text = extractor.getText();

            StringBuilder sb = new StringBuilder();
            sb.append("Documento: ").append(file.getName()).append("\n");
            sb.append("─".repeat(60)).append("\n");

            if (text.isBlank()) {
                sb.append("(documento sin texto extraíble)");
            } else if (text.length() > maxChars) {
                sb.append(text, 0, maxChars)
                  .append("\n\n[... texto truncado a ").append(maxChars).append(" caracteres.]");
            } else {
                sb.append(text);
            }
            return sb.toString();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .docx: " + e.getMessage());
        }
    }

    private String extractTextDoc(File file, Map<String, Object> args) {
        int maxChars = num(args, "max_chars", MAX_CHARS_DEFAULT);
        try (HWPFDocument doc = new HWPFDocument(new FileInputStream(file))) {
            WordExtractor extractor = new WordExtractor(doc);
            String text = extractor.getText();

            StringBuilder sb = new StringBuilder();
            sb.append("Documento: ").append(file.getName()).append("  (.doc — solo lectura)\n");
            sb.append("─".repeat(60)).append("\n");
            if (text.length() > maxChars)
                sb.append(text, 0, maxChars).append("\n\n[... truncado a ").append(maxChars).append(" chars.]");
            else
                sb.append(text);
            return sb.toString();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .doc: " + e.getMessage());
        }
    }

    // =========================================================================
    // info
    // =========================================================================

    private String infoDocx(File file) {
        try (XWPFDocument doc = openDocx(file)) {
            var props = doc.getProperties();
            var core  = props.getCoreProperties();
            var ext   = props.getExtendedProperties().getUnderlyingProperties();
            var sdf   = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

            StringBuilder sb = new StringBuilder();
            sb.append("Fichero:    ").append(file.getAbsolutePath()).append("\n");
            sb.append("Tamaño:     ").append(humanSize(file.length())).append("\n");
            sb.append("Formato:    .docx (OOXML)\n");
            sb.append("Párrafos:   ").append(doc.getParagraphs().size()).append("\n");
            sb.append("Tablas:     ").append(doc.getTables().size()).append("\n");
            sb.append("Imágenes:   ").append(doc.getAllPictures().size()).append("\n");
            sb.append("\n");
            if (core.getTitle() != null)   sb.append("Título:     ").append(core.getTitle()).append("\n");
            if (core.getCreator() != null) sb.append("Autor:      ").append(core.getCreator()).append("\n");
            if (core.getLastModifiedByUser() != null)
                sb.append("Últ. editor:").append(core.getLastModifiedByUser()).append("\n");
            if (core.getSubject() != null) sb.append("Asunto:     ").append(core.getSubject()).append("\n");
            if (core.getDescription() != null) sb.append("Descripción:").append(core.getDescription()).append("\n");
            sb.append("\n");
            if (core.getCreated() != null)
                sb.append("Creado:     ").append(sdf.format(core.getCreated())).append("\n");
            if (core.getModified() != null)
                sb.append("Modificado: ").append(sdf.format(core.getModified())).append("\n");
            if (ext.getPages() > 0)
                sb.append("Páginas:    ").append(ext.getPages()).append(" (guardado en propiedades)\n");
            if (ext.getWords() > 0)
                sb.append("Palabras:   ").append(ext.getWords()).append("\n");
            if (ext.getCharacters() > 0)
                sb.append("Caracteres: ").append(ext.getCharacters()).append("\n");

            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .docx: " + e.getMessage());
        }
    }

    private String infoDoc(File file) {
        try (HWPFDocument doc = new HWPFDocument(new FileInputStream(file))) {
            var si = doc.getSummaryInformation();
            var sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

            StringBuilder sb = new StringBuilder();
            sb.append("Fichero:  ").append(file.getAbsolutePath()).append("\n");
            sb.append("Tamaño:   ").append(humanSize(file.length())).append("\n");
            sb.append("Formato:  .doc (BIFF/HWPF — solo lectura)\n");
            if (si != null) {
                if (si.getTitle()  != null) sb.append("Título:   ").append(si.getTitle()).append("\n");
                if (si.getAuthor() != null) sb.append("Autor:    ").append(si.getAuthor()).append("\n");
                if (si.getCreateDateTime() != null)
                    sb.append("Creado:   ").append(sdf.format(si.getCreateDateTime())).append("\n");
                if (si.getLastSaveDateTime() != null)
                    sb.append("Guardado: ").append(sdf.format(si.getLastSaveDateTime())).append("\n");
                sb.append("Páginas:  ").append(si.getPageCount()).append("\n");
                sb.append("Palabras: ").append(si.getWordCount()).append("\n");
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .doc: " + e.getMessage());
        }
    }

    // =========================================================================
    // list_sections
    // =========================================================================

    private String listSectionsDocx(File file) {
        try (XWPFDocument doc = openDocx(file)) {
            StringBuilder sb = new StringBuilder();
            sb.append(file.getName()).append("  —  estructura de secciones\n\n");

            int idx = 0;
            for (XWPFParagraph p : doc.getParagraphs()) {
                String style = p.getStyle();
                String text  = p.getText().strip();
                if (text.isEmpty()) continue;

                // Sangría para headings
                String indent = "";
                int level = headingLevel(style);
                if (level == 1) indent = "";
                else if (level == 2) indent = "  ";
                else if (level >= 3) indent = "    ";

                String styleName = style != null ? style : "Normal";
                sb.append(String.format("%-4d  %-15s  %s%s%n",
                    ++idx, styleName, indent,
                    text.length() > 70 ? text.substring(0, 67) + "..." : text));
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .docx: " + e.getMessage());
        }
    }

    private String listSectionsDoc(File file) {
        try (HWPFDocument doc = new HWPFDocument(new FileInputStream(file))) {
            WordExtractor extractor = new WordExtractor(doc);
            String[] paras = extractor.getParagraphText();

            StringBuilder sb = new StringBuilder();
            sb.append(file.getName()).append("  —  párrafos (.doc — sin información de estilo completa)\n\n");
            int idx = 0;
            for (String p : paras) {
                p = p.strip();
                if (!p.isEmpty()) {
                    sb.append(String.format("%-4d  %s%n", ++idx,
                        p.length() > 80 ? p.substring(0, 77) + "..." : p));
                }
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .doc: " + e.getMessage());
        }
    }

    // =========================================================================
    // read_tables
    // =========================================================================

    private String readTablesDocx(File file) {
        try (XWPFDocument doc = openDocx(file)) {
            List<XWPFTable> tables = doc.getTables();
            if (tables.isEmpty()) return "El documento no contiene tablas.";

            StringBuilder sb = new StringBuilder();
            sb.append(file.getName()).append("  —  ").append(tables.size()).append(" tabla(s)\n");

            for (int t = 0; t < tables.size(); t++) {
                sb.append("\n=== Tabla ").append(t + 1).append(" ===\n");
                XWPFTable table = tables.get(t);

                // Calcular anchos de columnas
                int cols = table.getRows().stream()
                    .mapToInt(r -> r.getTableCells().size()).max().orElse(0);
                int[] widths = new int[cols];
                List<List<String>> rows = new ArrayList<>();

                for (XWPFTableRow row : table.getRows()) {
                    List<String> cells = new ArrayList<>();
                    List<XWPFTableCell> tcells = row.getTableCells();
                    for (int c = 0; c < cols; c++) {
                        String val = c < tcells.size() ? tcells.get(c).getText().strip() : "";
                        if (val.length() > 40) val = val.substring(0, 37) + "...";
                        cells.add(val);
                        widths[c] = Math.max(widths[c], val.length());
                    }
                    rows.add(cells);
                }

                for (List<String> row : rows) {
                    for (int c = 0; c < cols; c++) {
                        String val = c < row.size() ? row.get(c) : "";
                        sb.append(String.format("%-" + Math.max(widths[c], 1) + "s", val));
                        if (c < cols - 1) sb.append("  │  ");
                    }
                    sb.append("\n");
                }
            }
            return sb.toString().stripTrailing();
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .docx: " + e.getMessage());
        }
    }

    // =========================================================================
    // search
    // =========================================================================

    private String searchDocx(File file, Map<String, Object> args) {
        String patternStr = req(args, "pattern");
        boolean useRegex  = bool(args, "regex", false);
        Pattern compiled  = compilePattern(patternStr, useRegex);

        List<String> hits = new ArrayList<>();

        try (XWPFDocument doc = openDocx(file)) {
            int paraIdx = 0;
            for (XWPFParagraph p : doc.getParagraphs()) {
                paraIdx++;
                String text = p.getText();
                Matcher m = compiled.matcher(text);
                while (m.find() && hits.size() < MAX_SEARCH_HITS) {
                    int start = Math.max(0, m.start() - CONTEXT_CHARS / 2);
                    int end   = Math.min(text.length(), m.end() + CONTEXT_CHARS / 2);
                    String ctx = text.substring(start, end).replace("\n", " ").strip();
                    hits.add(String.format("párr.%-4d  %s", paraIdx, ctx));
                }
                if (hits.size() >= MAX_SEARCH_HITS) break;
            }
            // Buscar también en tablas
            if (hits.size() < MAX_SEARCH_HITS) {
                int tIdx = 0;
                for (XWPFTable table : doc.getTables()) {
                    tIdx++;
                    for (XWPFTableRow row : table.getRows()) {
                        for (XWPFTableCell cell : row.getTableCells()) {
                            String text = cell.getText();
                            Matcher m = compiled.matcher(text);
                            if (m.find() && hits.size() < MAX_SEARCH_HITS) {
                                hits.add(String.format("tabla.%-3d  %s",
                                    tIdx, text.replace("\n", " ").strip()));
                            }
                        }
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .docx: " + e.getMessage());
        }

        return formatSearchResults(patternStr, file.getName(), hits);
    }

    private String searchDoc(File file, Map<String, Object> args) {
        String patternStr = req(args, "pattern");
        boolean useRegex  = bool(args, "regex", false);
        Pattern compiled  = compilePattern(patternStr, useRegex);

        List<String> hits = new ArrayList<>();
        try (HWPFDocument doc = new HWPFDocument(new FileInputStream(file))) {
            WordExtractor extractor = new WordExtractor(doc);
            int idx = 0;
            for (String para : extractor.getParagraphText()) {
                idx++;
                Matcher m = compiled.matcher(para);
                if (m.find() && hits.size() < MAX_SEARCH_HITS) {
                    hits.add(String.format("párr.%-4d  %s", idx, para.strip()));
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Error leyendo .doc: " + e.getMessage());
        }

        return formatSearchResults(patternStr, file.getName(), hits);
    }

    private String formatSearchResults(String pattern, String filename, List<String> hits) {
        if (hits.isEmpty())
            return "Sin coincidencias para «" + pattern + "» en " + filename;

        StringBuilder sb = new StringBuilder();
        sb.append(hits.size()).append(" coincidencia(s)");
        if (hits.size() >= MAX_SEARCH_HITS)
            sb.append(" (límite de ").append(MAX_SEARCH_HITS).append(" alcanzado)");
        sb.append("  —  ").append(filename).append("\n");
        sb.append("─".repeat(60)).append("\n");
        for (String h : hits) sb.append(h).append("\n");
        return sb.toString().stripTrailing();
    }

    // =========================================================================
    // replace_text  (solo .docx)
    // =========================================================================

    private String replaceTextDocx(File file, Map<String, Object> args) {
        String oldText = req(args, "old_text");
        String newText = req(args, "new_text");

        try (XWPFDocument doc = openDocx(file)) {
            int replacements = 0;

            // Reemplazar en párrafos normales
            for (XWPFParagraph para : doc.getParagraphs()) {
                replacements += replaceParagraph(para, oldText, newText);
            }
            // Reemplazar en tablas
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        for (XWPFParagraph para : cell.getParagraphs()) {
                            replacements += replaceParagraph(para, oldText, newText);
                        }
                    }
                }
            }
            // Reemplazar en encabezados/pies
            for (XWPFHeader header : doc.getHeaderList()) {
                for (XWPFParagraph para : header.getParagraphs()) {
                    replacements += replaceParagraph(para, oldText, newText);
                }
            }
            for (XWPFFooter footer : doc.getFooterList()) {
                for (XWPFParagraph para : footer.getParagraphs()) {
                    replacements += replaceParagraph(para, oldText, newText);
                }
            }

            if (replacements == 0)
                return "No se encontró «" + oldText + "» en " + file.getName() + ". Sin cambios.";

            saveDocx(doc, file);
            return "Realizadas " + replacements + " sustitución(es) de «" + oldText + "» → «" +
                   newText + "»  →  " + file.getAbsolutePath();

        } catch (IOException e) {
            throw new RuntimeException("Error manipulando .docx: " + e.getMessage());
        }
    }

    /**
     * Reemplaza texto dentro de un párrafo preservando los runs.
     * Estrategia simple: busca en el texto combinado de todos los runs y
     * reescribe el primero con el texto completo modificado (manteniendo el estilo
     * del primer run). Funciona bien para textos sin saltos de estilo en medio.
     */
    private int replaceParagraph(XWPFParagraph para, String oldText, String newText) {
        String combined = para.getText();
        if (!combined.contains(oldText)) return 0;

        String updated = combined.replace(oldText, newText);
        int count = (combined.length() - combined.replace(oldText, "").length()) / oldText.length();

        // Borrar todos los runs y poner el texto en el primero
        List<XWPFRun> runs = para.getRuns();
        if (runs.isEmpty()) return 0;

        // Guardar estilo del primer run
        XWPFRun first = runs.get(0);
        boolean bold   = first.isBold();
        boolean italic = first.isItalic();
        String  color  = first.getColor();
        int     size   = first.getFontSize();
        String  font   = first.getFontFamily();

        // Limpiar todos los runs
        for (int i = runs.size() - 1; i >= 0; i--) {
            para.removeRun(i);
        }

        // Crear run único con el texto reemplazado
        XWPFRun newRun = para.createRun();
        newRun.setText(updated);
        newRun.setBold(bold);
        newRun.setItalic(italic);
        if (color != null) newRun.setColor(color);
        if (size > 0) newRun.setFontSize(size);
        if (font != null) newRun.setFontFamily(font);

        return count;
    }

    // =========================================================================
    // append_text  (solo .docx)
    // =========================================================================

    @SuppressWarnings("unchecked")
    private String appendTextDocx(File file, Map<String, Object> args) {
        Object rawParas = args.get("paragraphs");
        if (rawParas == null)
            throw new IllegalArgumentException("Falta el parámetro 'paragraphs' (lista de textos)");

        List<Object> paraList = (List<Object>) rawParas;
        String styleName = (String) args.getOrDefault("style", "Normal");

        try (XWPFDocument doc = openDocx(file)) {
            int added = 0;
            for (Object item : paraList) {
                String text = item == null ? "" : item.toString();
                XWPFParagraph para = doc.createParagraph();
                if (styleName != null && !styleName.isBlank()) {
                    try { para.setStyle(styleName); } catch (Exception ignored) {}
                }
                XWPFRun run = para.createRun();
                run.setText(text);
                added++;
            }

            saveDocx(doc, file);
            return "Añadidos " + added + " párrafo(s) con estilo '" + styleName + "'  →  " +
                   file.getAbsolutePath();

        } catch (IOException e) {
            throw new RuntimeException("Error manipulando .docx: " + e.getMessage());
        }
    }

    // =========================================================================
    // create  (solo .docx)
    // =========================================================================

    @SuppressWarnings("unchecked")
    private String createDocx(File file, Map<String, Object> args) {
        Object rawParas = args.get("paragraphs");
        if (rawParas == null)
            throw new IllegalArgumentException("Falta el parámetro 'paragraphs' (lista de textos)");

        List<Object> paraList = (List<Object>) rawParas;
        String title     = (String) args.get("title");
        String styleName = (String) args.getOrDefault("style", "Normal");

        try (XWPFDocument doc = new XWPFDocument()) {
            if (title != null && !title.isBlank()) {
                XWPFParagraph tp = doc.createParagraph();
                try { tp.setStyle("Heading1"); } catch (Exception ignored) {}
                XWPFRun tr = tp.createRun();
                tr.setText(title);
                tr.setBold(true);
                tr.setFontSize(16);
            }

            int added = 0;
            for (Object item : paraList) {
                String text = item == null ? "" : item.toString();
                XWPFParagraph para = doc.createParagraph();
                if (styleName != null && !styleName.isBlank()) {
                    try { para.setStyle(styleName); } catch (Exception ignored) {}
                }
                XWPFRun run = para.createRun();
                run.setText(text);
                added++;
            }

            if (title != null && !title.isBlank() && doc.getProperties() != null) {
                doc.getProperties().getCoreProperties().setTitle(title.strip());
            }

            saveDocx(doc, file);
            return "Creado " + file.getAbsolutePath()
                 + (title != null ? "  |  título: «" + title + "»" : "")
                 + "  |  " + added + " párrafo(s)";

        } catch (IOException e) {
            throw new RuntimeException("Error creando .docx: " + e.getMessage());
        }
    }

    // =========================================================================
    // Helpers internos
    // =========================================================================

    private XWPFDocument openDocx(File file) throws IOException {
        return new XWPFDocument(new FileInputStream(file));
    }

    private void saveDocx(XWPFDocument doc, File file) throws IOException {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs())
            throw new IOException("No se pudo crear el directorio: " + parent);
        File tmp = new File(parent, file.getName() + ".mcp_tmp");
        // D1 (fix-excel-word-tmp-cleanup): si la escritura del temporal o el
        // reemplazo fallan, se elimina el temporal y el error se propaga
        // (el adaptador lo convierte en isError).
        try {
            try (OutputStream os = new FileOutputStream(tmp)) {
                doc.write(os);
            }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Files.deleteIfExists(tmp.toPath());
            throw e;
        }
    }

    private Pattern compilePattern(String patternStr, boolean useRegex) {
        try {
            return useRegex
                ? Pattern.compile(patternStr, Pattern.CASE_INSENSITIVE)
                : Pattern.compile(Pattern.quote(patternStr), Pattern.CASE_INSENSITIVE);
        } catch (Exception e) {
            throw new IllegalArgumentException("Expresión regular inválida: " + e.getMessage());
        }
    }

    /** Devuelve el nivel de heading (1=H1, 2=H2…) o 0 si no es heading. */
    private int headingLevel(String style) {
        if (style == null) return 0;
        style = style.toLowerCase();
        for (int i = 1; i <= 6; i++) {
            if (style.equals("heading" + i) || style.equals("heading " + i)) return i;
        }
        return 0;
    }

    private String humanSize(long bytes) {
        if (bytes < 1024)         return bytes + " B";
        if (bytes < 1024L * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024));
    }

    private String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }

    private int num(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        if (v == null) return def;
        return ((Number) v).intValue();
    }

    private boolean bool(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }
}
