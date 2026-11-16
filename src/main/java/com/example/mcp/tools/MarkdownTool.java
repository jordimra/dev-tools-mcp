package com.example.mcp.tools;

import com.example.mcp.Tool;
import com.example.mcp.markdown.MarkdownBlock;
import com.example.mcp.markdown.MarkdownBlockParser;
import com.example.mcp.pdf.MarkdownPdfRenderer;
import com.example.mcp.pdf.PdfLayout;

import org.apache.pdfbox.pdmodel.PDDocument;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/**
 * Herramienta MCP para Markdown.
 * Sin dependencias externas: implementa un subconjunto de CommonMark.
 *
 * Operaciones ("action"):
 *   to_html       — convierte Markdown a HTML completo
 *   to_text       — convierte Markdown a texto plano (strips de sintaxis)
 *   to_pdf        — exporta a PDF nativo formateado (PDFBox; change add-markdown-to-pdf)
 *   extract_toc   — extrae la tabla de contenidos (headings)
 *   extract_links — extrae todos los enlaces del documento
 *   summary       — devuelve el primer párrafo + estadísticas básicas
 *
 * Puede recibir el contenido por "content" (string) o "path" (fichero).
 */
public class MarkdownTool implements Tool {

    @Override
    public String name() { return "markdown"; }

    @Override
    public String description() {
        return "Procesa Markdown: convierte a HTML, texto plano o PDF nativo formateado, " +
               "extrae tabla de contenidos, lista enlaces, o genera un resumen. Parámetro 'action': " +
               "to_html | to_text | to_pdf | extract_toc | extract_links | summary. " +
               "Para to_pdf: 'output_path' (opcional; defecto: carpeta y basename del origen con .pdf) " +
               "y 'title' (opcional, metadatos del PDF).";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
            "type", "object",
            "properties", Map.of(
                "action",  Map.of("type", "string",
                    "enum", List.of("to_html","to_text","to_pdf","extract_toc","extract_links","summary")),
                "content", Map.of("type", "string",
                    "description", "Texto Markdown a procesar"),
                "path",    Map.of("type", "string",
                    "description", "Ruta a un fichero .md (alternativa a 'content')"),
                "title",   Map.of("type", "string",
                    "description", "Título del documento (to_html: <title>; to_pdf: metadatos)"),
                "output_path", Map.of("type", "string",
                    "description", "Ruta del PDF a generar (solo para to_pdf; opcional)")
            ),
            "required", List.of("action")
        );
    }

    @Override
    public String execute(Map<String, Object> args) {
        String action = req(args, "action");
        String md = getMarkdown(args);
        return switch (action) {
            case "to_html"       -> toHtml(md, (String) args.get("title"));
            case "to_text"       -> toText(md);
            case "to_pdf"        -> toPdf(md, args);
            case "extract_toc"   -> extractToc(md);
            case "extract_links" -> extractLinks(md);
            case "summary"       -> summary(md);
            default -> throw new IllegalArgumentException("Acción desconocida: " + action);
        };
    }

    // -------------------------------------------------------------------------
    // Conversión Markdown → HTML
    // -------------------------------------------------------------------------

    private String toHtml(String md, String title) {
        String body = convertToHtml(md);
        String t = title != null ? escHtml(title) : "Documento";
        return """
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="UTF-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>%s</title>
              <style>
                body{font-family:system-ui,sans-serif;max-width:800px;margin:2em auto;
                     padding:0 1em;line-height:1.65;color:#1a1a1a}
                pre{background:#f4f4f4;padding:1em;border-radius:4px;overflow-x:auto}
                code{background:#f4f4f4;padding:2px 5px;border-radius:3px;font-size:.9em}
                pre code{background:none;padding:0}
                blockquote{border-left:4px solid #ccc;margin:0;padding-left:1em;color:#555}
                table{border-collapse:collapse;width:100%%}
                th,td{border:1px solid #ccc;padding:.5em .75em;text-align:left}
                th{background:#f0f0f0}
                img{max-width:100%%}
                h1,h2,h3,h4,h5,h6{line-height:1.3}
                hr{border:none;border-top:1px solid #ddd}
              </style>
            </head>
            <body>
            %s
            </body>
            </html>
            """.formatted(t, body);
    }

    private String convertToHtml(String md) {
        // Normalizar saltos de línea
        String text = md.replace("\r\n", "\n").replace("\r", "\n");

        // Separar en bloques
        String[] blocks = text.split("\n\n+");
        StringBuilder html = new StringBuilder();

        for (String block : blocks) {
            block = block.strip();
            if (block.isEmpty()) continue;

            // Bloque de código (``` o ~~~)
            if (block.startsWith("```") || block.startsWith("~~~")) {
                html.append(codeBlock(block));

            // Cita (blockquote)
            } else if (block.lines().allMatch(l -> l.startsWith("> "))) {
                String inner = block.lines()
                    .map(l -> l.substring(2))
                    .collect(java.util.stream.Collectors.joining("\n"));
                html.append("<blockquote>").append(convertToHtml(inner)).append("</blockquote>\n");

            // Regla horizontal
            } else if (block.matches("^(---+|\\*\\*\\*+|___+)\\s*$")) {
                html.append("<hr>\n");

            // Tabla
            } else if (isTable(block)) {
                html.append(table(block));

            // Lista no ordenada
            } else if (block.lines().allMatch(l -> l.matches("^([-*+] |  .*).*"))) {
                html.append(list(block, false));

            // Lista ordenada
            } else if (block.lines().allMatch(l -> l.matches("^(\\d+\\. |  .*).*"))) {
                html.append(list(block, true));

            // Heading
            } else if (block.startsWith("#")) {
                html.append(heading(block));

            // Párrafo
            } else {
                // Puede contener múltiples líneas con <br> implícitos
                String para = Arrays.stream(block.split("\n"))
                    .map(this::inlineHtml)
                    .collect(java.util.stream.Collectors.joining("\n"));
                html.append("<p>").append(para).append("</p>\n");
            }
        }
        return html.toString();
    }

    private String heading(String block) {
        // Primera línea determina el nivel
        String line = block.split("\n")[0];
        int level = 0;
        while (level < line.length() && line.charAt(level) == '#') level++;
        level = Math.min(level, 6);
        String text = line.substring(level).strip();
        String id = text.toLowerCase().replaceAll("[^a-z0-9]+", "-");
        String tag = "h" + level;
        return "<" + tag + " id=\"" + id + "\">" + inlineHtml(text) + "</" + tag + ">\n";
    }

    private String codeBlock(String block) {
        String[] lines = block.split("\n");
        String fence = lines[0];
        String lang = fence.replaceAll("[`~]+", "").strip();
        StringBuilder code = new StringBuilder();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].equals(fence.replaceAll("[^`~]", "")) || lines[i].startsWith(fence.replaceAll("[^`~]",""))) break;
            if (i > 1) code.append("\n");
            code.append(escHtml(lines[i]));
        }
        String cls = lang.isEmpty() ? "" : " class=\"language-" + escHtml(lang) + "\"";
        return "<pre><code" + cls + ">" + code + "</code></pre>\n";
    }

    private String list(String block, boolean ordered) {
        String tag = ordered ? "ol" : "ul";
        StringBuilder sb = new StringBuilder("<").append(tag).append(">\n");
        // Recolectar items (incluye continuaciones indentadas)
        List<String> items = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String line : block.split("\n")) {
            if (line.matches("^([-*+] |\\d+\\. ).*")) {
                if (cur.length() > 0) items.add(cur.toString().strip());
                cur = new StringBuilder(line.replaceFirst("^([-*+] |\\d+\\. )", ""));
            } else {
                cur.append(" ").append(line.strip());
            }
        }
        if (cur.length() > 0) items.add(cur.toString().strip());
        for (String item : items)
            sb.append("<li>").append(inlineHtml(item)).append("</li>\n");
        sb.append("</").append(tag).append(">\n");
        return sb.toString();
    }

    private boolean isTable(String block) {
        String[] lines = block.split("\n");
        return lines.length >= 2 && lines[0].contains("|") && lines[1].matches("[|\\- :]+");
    }

    private String table(String block) {
        String[] lines = block.split("\n");
        StringBuilder sb = new StringBuilder("<table>\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].matches("[|\\- :]+")) continue; // separador
            String tag = (i == 0) ? "th" : "td";
            String[] cells = lines[i].split("\\|");
            sb.append("<tr>");
            for (String cell : cells) {
                String c = cell.strip();
                if (!c.isEmpty()) sb.append("<").append(tag).append(">")
                    .append(inlineHtml(c)).append("</").append(tag).append(">");
            }
            sb.append("</tr>\n");
        }
        sb.append("</table>\n");
        return sb.toString();
    }

    /** Procesa inline: bold, italic, code, links, images, strikethrough. */
    private String inlineHtml(String text) {
        // Código inline (primero, para no procesar su contenido)
        text = text.replaceAll("`([^`]+)`", "<code>$1</code>");
        // Negrita + cursiva
        text = text.replaceAll("\\*\\*\\*([^*]+)\\*\\*\\*", "<strong><em>$1</em></strong>");
        text = text.replaceAll("___([^_]+)___",             "<strong><em>$1</em></strong>");
        // Negrita
        text = text.replaceAll("\\*\\*([^*]+)\\*\\*", "<strong>$1</strong>");
        text = text.replaceAll("__([^_]+)__",          "<strong>$1</strong>");
        // Cursiva
        text = text.replaceAll("\\*([^*]+)\\*", "<em>$1</em>");
        text = text.replaceAll("_([^_]+)_",     "<em>$1</em>");
        // Tachado
        text = text.replaceAll("~~([^~]+)~~", "<s>$1</s>");
        // Imágenes (antes que links)
        text = text.replaceAll("!\\[([^]]*)]\\(([^)]+)\\)", "<img src=\"$2\" alt=\"$1\">");
        // Links
        text = text.replaceAll("\\[([^]]+)]\\(([^)]+)\\)", "<a href=\"$2\">$1</a>");
        // Salto de línea duro (dos espacios al final)
        text = text.replaceAll("  $", "<br>");
        return text;
    }

    private String escHtml(String s) {
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&#39;");
    }

    // -------------------------------------------------------------------------
    // to_pdf (change add-markdown-to-pdf, DEC-M2..M6)
    // -------------------------------------------------------------------------

    /** Límite de entrada de to_pdf, igual que pdf create (DEC-M4). */
    static final int MAX_PDF_CHARS = 200_000;

    /**
     * to_pdf — genera un PDF nativo con el contenido formateado (DEC-M1/M2):
     * origen por 'content'/'path', destino por 'output_path' o carpeta del
     * origen + basename + '.pdf'; entrada ≤ {@link #MAX_PDF_CHARS}; guardado
     * atómico vía {@link PdfLayout#saveAtomic} (DEC-M5).
     */
    private String toPdf(String md, Map<String, Object> args) {
        if (md.length() > MAX_PDF_CHARS)
            throw new IllegalArgumentException(
                "to_pdf: el documento supera el límite de 200 000 caracteres");
        Path dest = destToPdf(args);
        String title = (String) args.get("title");
        List<MarkdownBlock> blocks = MarkdownBlockParser.parse(md);
        int pages;
        try (PDDocument doc = new PDDocument()) {
            if (title != null && !title.isBlank())
                doc.getDocumentInformation().setTitle(title.strip());
            pages = MarkdownPdfRenderer.render(doc, blocks); // DEC-M6
            PdfLayout.saveAtomic(doc, dest); // guardado atómico (DEC-M5)
        } catch (IOException e) {
            throw new RuntimeException("Error generando el PDF: " + e.getMessage(), e);
        }
        return "PDF creado: " + dest + " (" + pages + " página(s))";
    }

    /**
     * Destino de to_pdf (DEC-M3): 'output_path' si se indica; con entrada por
     * 'path', carpeta del origen + basename + '.pdf'; con entrada solo por
     * 'content' y sin 'output_path', error indicando el parámetro faltante.
     */
    private static Path destToPdf(Map<String, Object> args) {
        Object out = args.get("output_path");
        if (out != null && !out.toString().isBlank())
            return Path.of(out.toString()).toAbsolutePath().normalize();
        Object path = args.get("path");
        if (path == null)
            throw new IllegalArgumentException(
                "to_pdf con 'content' requiere 'output_path'");
        Path src = Path.of(path.toString()).toAbsolutePath().normalize();
        return src.getParent().resolve(basenameOf(src.getFileName().toString()) + ".pdf");
    }

    /** Nombre de fichero sin extensión (patrón de pdf convert). */
    private static String basenameOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    // -------------------------------------------------------------------------
    // Texto plano
    // -------------------------------------------------------------------------

    private String toText(String md) {
        String text = md.replace("\r\n","\n").replace("\r","\n");
        // Quitar bloques de código
        text = text.replaceAll("```[\\s\\S]*?```", "[código]");
        text = text.replaceAll("~~~[\\s\\S]*?~~~", "[código]");
        // Headings → solo el texto
        text = text.replaceAll("^#{1,6}\\s+", "").replaceAll("(?m)^#{1,6}\\s+", "");
        // Negritas, cursivas, tachados
        text = text.replaceAll("\\*\\*\\*([^*]+)\\*\\*\\*", "$1");
        text = text.replaceAll("___([^_]+)___",             "$1");
        text = text.replaceAll("\\*\\*([^*]+)\\*\\*",       "$1");
        text = text.replaceAll("__([^_]+)__",               "$1");
        text = text.replaceAll("\\*([^*]+)\\*",             "$1");
        text = text.replaceAll("_([^_]+)_",                 "$1");
        text = text.replaceAll("~~([^~]+)~~",               "$1");
        // Código inline
        text = text.replaceAll("`([^`]+)`", "$1");
        // Links e imágenes
        text = text.replaceAll("!\\[([^]]*)]\\([^)]+\\)", "$1");
        text = text.replaceAll("\\[([^]]+)]\\([^)]+\\)",   "$1");
        // Citas
        text = text.replaceAll("(?m)^> ?", "");
        // Items de lista
        text = text.replaceAll("(?m)^([-*+]|\\d+\\.) ", "• ");
        // Reglas horizontales
        text = text.replaceAll("(?m)^(---+|\\*\\*\\*+|___+)\\s*$", "────────────");
        // Limpiar múltiples líneas en blanco
        text = text.replaceAll("\n{3,}", "\n\n");
        return text.strip();
    }

    // -------------------------------------------------------------------------
    // Tabla de contenidos
    // -------------------------------------------------------------------------

    private String extractToc(String md) {
        List<String> toc = new ArrayList<>();
        for (String line : md.split("\n")) {
            Matcher m = Pattern.compile("^(#{1,6})\\s+(.+)").matcher(line);
            if (m.matches()) {
                int level = m.group(1).length();
                String text = m.group(2).strip();
                String indent = "  ".repeat(level - 1);
                String anchor = text.toLowerCase().replaceAll("[^a-z0-9]+","-");
                toc.add(indent + "- [" + text + "](#" + anchor + ")");
            }
        }
        if (toc.isEmpty()) return "Sin headings en el documento.";
        return String.join("\n", toc);
    }

    // -------------------------------------------------------------------------
    // Extracción de enlaces
    // -------------------------------------------------------------------------

    private String extractLinks(String md) {
        List<String[]> links = new ArrayList<>();
        // [texto](url)
        Matcher m1 = Pattern.compile("!?\\[([^]]*)]\\(([^)]+)\\)").matcher(md);
        while (m1.find()) {
            boolean isImg = m1.group(0).startsWith("!");
            links.add(new String[]{ isImg ? "IMG" : "LINK", m1.group(1), m1.group(2) });
        }
        // <url>
        Matcher m2 = Pattern.compile("<(https?://[^>]+)>").matcher(md);
        while (m2.find()) links.add(new String[]{"URL", "", m2.group(1)});

        if (links.isEmpty()) return "Sin enlaces en el documento.";

        List<String> headers = List.of("tipo", "texto", "url");
        List<List<String>> rows = new ArrayList<>();
        for (String[] l : links) rows.add(List.of(l[0], l[1], l[2]));
        return links.size() + " enlace(s):\n\n" + formatTable(headers, rows);
    }

    // -------------------------------------------------------------------------
    // Resumen
    // -------------------------------------------------------------------------

    private String summary(String md) {
        int words = md.split("\\s+").length;
        int lines = md.split("\n").length;
        long headings = Arrays.stream(md.split("\n")).filter(l -> l.matches("^#{1,6}\\s+.*")).count();
        long codeBlocks = Pattern.compile("```").matcher(md).results().count() / 2;
        long links = Pattern.compile("\\[([^]]+)]\\(([^)]+)\\)").matcher(md).results().count();

        // Primer párrafo de texto real
        String firstPara = Arrays.stream(md.split("\n\n"))
            .map(String::strip)
            .filter(b -> !b.isEmpty() && !b.startsWith("#") && !b.startsWith("```") && !b.startsWith("|"))
            .findFirst()
            .map(b -> toText(b))
            .orElse("(sin párrafo introductorio)");

        return """
            Palabras:      %d
            Líneas:        %d
            Headings:      %d
            Bloques código:%d
            Enlaces:       %d

            Primer párrafo:
            %s
            """.formatted(words, lines, headings, codeBlocks, links, firstPara);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private String getMarkdown(Map<String, Object> args) {
        if (args.containsKey("content")) return args.get("content").toString();
        if (args.containsKey("path")) {
            try { return Files.readString(Path.of(args.get("path").toString()), StandardCharsets.UTF_8); }
            catch (IOException e) { throw new RuntimeException("Error leyendo fichero: " + e.getMessage()); }
        }
        throw new IllegalArgumentException("Se necesita 'content' o 'path'");
    }

    private String req(Map<String, Object> args, String key) {
        Object v = args.get(key);
        if (v == null) throw new IllegalArgumentException("Falta el parámetro '" + key + "'");
        return v.toString();
    }

    private String formatTable(List<String> headers, List<List<String>> rows) {
        int cols = headers.size();
        int[] widths = new int[cols];
        for (int i = 0; i < cols; i++) widths[i] = headers.get(i).length();
        for (List<String> row : rows)
            for (int i = 0; i < cols && i < row.size(); i++)
                widths[i] = Math.max(widths[i], Math.min(row.get(i).length(), 80));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols; i++) sb.append(pad(headers.get(i), widths[i])).append(i<cols-1?"  ":"");
        sb.append("\n");
        for (int i = 0; i < cols; i++) sb.append("-".repeat(widths[i])).append(i<cols-1?"  ":"");
        sb.append("\n");
        for (List<String> row : rows) {
            for (int i = 0; i < cols; i++) {
                String cell = i < row.size() ? row.get(i) : "";
                if (cell.length() > 80) cell = cell.substring(0, 77) + "...";
                sb.append(pad(cell, widths[i])).append(i<cols-1?"  ":"");
            }
            sb.append("\n");
        }
        return sb.toString().stripTrailing();
    }

    private String pad(String s, int w) {
        return s.length() >= w ? s : s + " ".repeat(w - s.length());
    }
}
