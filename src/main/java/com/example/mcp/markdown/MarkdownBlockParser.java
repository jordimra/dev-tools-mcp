package com.example.mcp.markdown;

import java.util.ArrayList;
import java.util.List;

/**
 * Parser de Markdown a {@link MarkdownBlock} para el renderizado a PDF
 * (change add-markdown-to-pdf, DEC-M6): misma detección y orden de bloques que
 * {@code MarkdownTool.convertToHtml} (fence → cita → hr → tabla → lista →
 * heading → párrafo) y parser inline propio (negrita, cursiva, código,
 * enlaces → texto, imágenes → {@code alt}; el tachado queda literal, fuera del
 * subconjunto PDF).
 */
public final class MarkdownBlockParser {

    private MarkdownBlockParser() { }

    /** Parsea un documento Markdown completo en bloques. */
    public static List<MarkdownBlock> parse(String md) {
        String text = md.replace("\r\n", "\n").replace("\r", "\n");
        List<MarkdownBlock> blocks = new ArrayList<>();
        for (String raw : text.split("\n\n+")) {
            String block = raw.strip();
            if (block.isEmpty()) continue;
            blocks.add(parseBlock(block));
        }
        return blocks;
    }

    private static MarkdownBlock parseBlock(String block) {
        // Bloque de código (``` o ~~~)
        if (block.startsWith("```") || block.startsWith("~~~"))
            return new MarkdownBlock.Codigo(codeContent(block));

        // Cita (blockquote)
        if (block.lines().allMatch(l -> l.startsWith("> "))) {
            List<List<MarkdownSpan>> lines = new ArrayList<>();
            for (String l : block.lines().toList())
                lines.add(inline(l.substring(2)));
            return new MarkdownBlock.Cita(lines);
        }

        // Regla horizontal
        if (block.matches("^(---+|\\*\\*\\*+|___+)\\s*$"))
            return new MarkdownBlock.Hr();

        // Tabla
        if (isTable(block))
            return parseTable(block);

        // Lista no ordenada
        if (block.lines().allMatch(l -> l.matches("^([-*+] |  .*).*")))
            return new MarkdownBlock.Lista(false, listItems(block));

        // Lista ordenada
        if (block.lines().allMatch(l -> l.matches("^(\\d+\\. |  .*).*")))
            return new MarkdownBlock.Lista(true, listItems(block));

        // Heading
        if (block.startsWith("#")) {
            String line = block.split("\n")[0];
            int level = 0;
            while (level < line.length() && line.charAt(level) == '#') level++;
            return new MarkdownBlock.Heading(Math.min(level, 6), inline(line.substring(level).strip()));
        }

        // Párrafo
        List<List<MarkdownSpan>> lines = new ArrayList<>();
        for (String l : block.split("\n"))
            lines.add(inline(l));
        return new MarkdownBlock.Parrafo(lines);
    }

    /** Contenido de un fence: líneas hasta el fence de cierre (literal). */
    private static String codeContent(String block) {
        String[] lines = block.split("\n");
        String marker = lines[0].replaceAll("[^`~]", ""); // "```" o "~~~"
        List<String> body = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].startsWith(marker)) break;
            body.add(lines[i]);
        }
        return String.join("\n", body);
    }

    private static boolean isTable(String block) {
        String[] lines = block.split("\n");
        return lines.length >= 2 && lines[0].contains("|") && lines[1].matches("[|\\- :]+");
    }

    private static MarkdownBlock.Tabla parseTable(String block) {
        String[] lines = block.split("\n");
        List<String> header = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].matches("[|\\- :]+")) continue; // separador
            List<String> cells = new ArrayList<>();
            for (String cell : lines[i].split("\\|")) {
                String c = cell.strip();
                if (!c.isEmpty()) cells.add(c);
            }
            if (i == 0) header = cells;
            else rows.add(cells);
        }
        return new MarkdownBlock.Tabla(header, rows);
    }

    /** Items de lista (incluye continuaciones indentadas), con estilo inline. */
    private static List<List<MarkdownSpan>> listItems(String block) {
        List<String> texts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String line : block.split("\n")) {
            if (line.matches("^([-*+] |\\d+\\. ).*")) {
                if (cur.length() > 0) texts.add(cur.toString().strip());
                cur = new StringBuilder(line.replaceFirst("^([-*+] |\\d+\\. )", ""));
            } else {
                cur.append(" ").append(line.strip());
            }
        }
        if (cur.length() > 0) texts.add(cur.toString().strip());
        List<List<MarkdownSpan>> items = new ArrayList<>();
        for (String t : texts) items.add(inline(t));
        return items;
    }

    /**
     * Parser inline: negrita (** / __ / *** / ___), cursiva (* / _),
     * código (`), enlace → texto e imagen → {@code alt}. Escaneo recursivo
     * (el contenido entre marcadores se parsea de nuevo con los flags
     * acumulados), por lo que la sintaxis dentro de un span no se procesa en
     * su fuente de origen (p. ej. el código no recibe negrita).
     */
    static List<MarkdownSpan> inline(String text) {
        List<MarkdownSpan> out = new ArrayList<>();
        parseInline(text, false, false, out);
        return out;
    }

    private static void parseInline(String text, boolean bold, boolean italic, List<MarkdownSpan> out) {
        int i = 0;
        int n = text.length();
        StringBuilder plain = new StringBuilder();
        while (i < n) {
            char c = text.charAt(i);
            if (c == '`') {
                int j = text.indexOf('`', i + 1);
                if (j > i) {
                    flush(plain, bold, italic, out);
                    out.add(new MarkdownSpan(text.substring(i + 1, j), bold, italic, true));
                    i = j + 1;
                    continue;
                }
            } else if (c == '*' && i + 2 < n && text.charAt(i + 1) == '*' && text.charAt(i + 2) == '*') {
                int j = text.indexOf("***", i + 3);
                if (j > i + 2) {
                    flush(plain, bold, italic, out);
                    parseInline(text.substring(i + 3, j), true, true, out);
                    i = j + 3;
                    continue;
                }
            } else if (c == '*' && i + 1 < n && text.charAt(i + 1) == '*') {
                int j = text.indexOf("**", i + 2);
                if (j > i + 1) {
                    flush(plain, bold, italic, out);
                    parseInline(text.substring(i + 2, j), true, italic, out);
                    i = j + 2;
                    continue;
                }
            } else if (c == '*' ) {
                int j = text.indexOf('*', i + 1);
                if (j > i + 1) {
                    flush(plain, bold, italic, out);
                    parseInline(text.substring(i + 1, j), bold, true, out);
                    i = j + 1;
                    continue;
                }
            } else if (c == '_' && i + 2 < n && text.charAt(i + 1) == '_' && text.charAt(i + 2) == '_') {
                int j = text.indexOf("___", i + 3);
                if (j > i + 2) {
                    flush(plain, bold, italic, out);
                    parseInline(text.substring(i + 3, j), true, true, out);
                    i = j + 3;
                    continue;
                }
            } else if (c == '_' && i + 1 < n && text.charAt(i + 1) == '_') {
                int j = text.indexOf("__", i + 2);
                if (j > i + 1) {
                    flush(plain, bold, italic, out);
                    parseInline(text.substring(i + 2, j), true, italic, out);
                    i = j + 2;
                    continue;
                }
            } else if (c == '_') {
                int j = text.indexOf('_', i + 1);
                if (j > i + 1) {
                    flush(plain, bold, italic, out);
                    parseInline(text.substring(i + 1, j), bold, true, out);
                    i = j + 1;
                    continue;
                }
            } else if (c == '!' && i + 1 < n && text.charAt(i + 1) == '[') {
                int j = text.indexOf(']', i + 2);
                if (j > i + 1 && j + 1 < n && text.charAt(j + 1) == '(') {
                    int k = text.indexOf(')', j + 2);
                    if (k > j + 1) {
                        flush(plain, bold, italic, out);
                        String alt = text.substring(i + 2, j);
                        if (!alt.isEmpty()) out.add(new MarkdownSpan(alt, bold, italic, false));
                        i = k + 1;
                        continue;
                    }
                }
            } else if (c == '[') {
                int j = text.indexOf(']', i + 1);
                if (j > i) {
                    int k = (j + 1 < n && text.charAt(j + 1) == '(')
                        ? text.indexOf(')', j + 2) : -1;
                    if (k > j + 1) {
                        flush(plain, bold, italic, out);
                        String label = text.substring(i + 1, j);
                        if (!label.isEmpty()) out.add(new MarkdownSpan(label, bold, italic, false));
                        i = k + 1;
                        continue;
                    }
                }
            }
            plain.append(c);
            i++;
        }
        flush(plain, bold, italic, out);
    }

    /** Vacía el buffer de texto plano como span (si no está vacío). */
    private static void flush(StringBuilder sb, boolean bold, boolean italic, List<MarkdownSpan> out) {
        String t = sb.toString();
        if (!t.isEmpty()) out.add(new MarkdownSpan(t, bold, italic, false));
        sb.setLength(0);
    }
}
