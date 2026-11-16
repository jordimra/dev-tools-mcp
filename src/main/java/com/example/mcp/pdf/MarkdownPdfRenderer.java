package com.example.mcp.pdf;

import com.example.mcp.markdown.MarkdownBlock;
import com.example.mcp.markdown.MarkdownSpan;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.awt.Color;
import java.io.IOException;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Renderizado Markdown → PDF (change add-markdown-to-pdf, DEC-M6): A4,
 * márgenes 50 pt, fuentes base 14 (sin embeber). Headings en negrita con
 * tamaño por nivel; párrafos 11 pt con reflow por palabras midiendo cada
 * palabra con su fuente; bloques de código en Courier 9.5 pt sobre fondo
 * gris claro sin partir líneas; listas y citas indentadas (citas en
 * cursiva); tablas como líneas de texto con cabecera en negrita; hr como
 * línea de 1 pt. Los saltos de página migran la línea completa.
 */
public final class MarkdownPdfRenderer {

    // Constantes de layout (DEC-M6)
    private static final float MARGIN = 50f;
    private static final float PAGE_W = PDRectangle.A4.getWidth();
    private static final float PAGE_H = PDRectangle.A4.getHeight();
    private static final float USABLE = PAGE_W - 2 * MARGIN;
    private static final float INDENT = 15f;          // listas y citas
    private static final float CODE_INDENT = 10f;     // bloque de código
    private static final float CODE_PAD = 6f;         // padding del fondo de código
    private static final float BODY = 11f;
    private static final float MONO = 9.5f;
    private static final float[] HEADING_SIZES = {0f, 18f, 15f, 13f, 12f, 11f, 10.5f};

    // Fuentes base 14 (todas disponibles sin embeber; subconjunto DEC-M6)
    private static final PDFont HELVETICA =
        new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDFont HELVETICA_BOLD =
        new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final PDFont HELVETICA_OBLIQUE =
        new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);
    private static final PDFont HELVETICA_BOLD_OBLIQUE =
        new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD_OBLIQUE);
    private static final PDFont COURIER =
        new PDType1Font(Standard14Fonts.FontName.COURIER);
    private static final PDFont COURIER_BOLD =
        new PDType1Font(Standard14Fonts.FontName.COURIER_BOLD);
    private static final PDFont COURIER_OBLIQUE =
        new PDType1Font(Standard14Fonts.FontName.COURIER_OBLIQUE);
    private static final PDFont COURIER_BOLD_OBLIQUE =
        new PDType1Font(Standard14Fonts.FontName.COURIER_BOLD_OBLIQUE);

    /** Palabra con su fuente y tamaño (reflow por palabras, DEC-M6).
        {@code spaceBefore}: había espacio antes de la palabra en el origen
        (evita añadir espacios inexistentes, p. ej. antes de puntuación). */
    private record Word(String text, PDFont font, float size, boolean spaceBefore) { }

    private final PDDocument doc;
    private PDPage page;
    private PDPageContentStream cs;
    private float y;

    private MarkdownPdfRenderer(PDDocument doc) throws IOException {
        this.doc = doc;
        this.page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        this.cs = new PDPageContentStream(doc, page);
        this.y = PAGE_H - MARGIN;
    }

    /** Dibuja los bloques en el documento; devuelve el número de páginas. */
    public static int render(PDDocument doc, List<MarkdownBlock> blocks) throws IOException {
        MarkdownPdfRenderer r = new MarkdownPdfRenderer(doc);
        for (MarkdownBlock b : blocks) {
            r.block(b);
        }
        r.cs.close();
        return doc.getNumberOfPages();
    }

    private void block(MarkdownBlock b) throws IOException {
        switch (b) {
            case MarkdownBlock.Heading h -> heading(h);
            case MarkdownBlock.Parrafo p -> {
                for (List<MarkdownSpan> line : p.lineas())
                    paragraph(line, MARGIN, false, 0f);
                spacing();
            }
            case MarkdownBlock.Lista l -> lista(l);
            case MarkdownBlock.Codigo c -> code(c);
            case MarkdownBlock.Cita c -> {
                for (List<MarkdownSpan> line : c.lineas())
                    paragraph(line, MARGIN + INDENT, true, 0f);
                spacing();
            }
            case MarkdownBlock.Tabla t -> table(t);
            case MarkdownBlock.Hr h -> hr();
        }
    }

    // ------------------------------------------------------------------
    // Headings
    // ------------------------------------------------------------------

    private void heading(MarkdownBlock.Heading h) throws IOException {
        String text = map1252(joinSpans(h.spans()));
        if (text.isEmpty()) return;
        float size = HEADING_SIZES[h.nivel()];
        boolean afterContent = y < PAGE_H - MARGIN - 0.1f;
        if (afterContent) ensureSpace(size + 6f);
        for (String visual : PdfLayout.wrap(HELVETICA_BOLD, size, text, USABLE)) {
            ensureSpace(size);
            drawText(HELVETICA_BOLD, size, MARGIN, visual);
            y -= size * 1.4f;
        }
        y -= 3f; // espaciado posterior
    }

    // ------------------------------------------------------------------
    // Párrafos (y citas/listas vía paragraph)
    // ------------------------------------------------------------------

    /**
     * Párrafo con reflow por palabras: cada palabra se mide con su propia
     * fuente (spans bold/italic/mono y combinaciones → base 14, DEC-M6).
     * {@code xStart}: origen de la línea; {@code forceItalic}: fuerza cursiva
     * (citas); {@code extraFirst}: ancho extra que resta a la primera línea.
     */
    private void paragraph(List<MarkdownSpan> spans, float xStart,
                           boolean forceItalic, float extraFirst) throws IOException {
        List<List<Word>> lines = wrapSpans(spans, xStart, extraFirst, BODY, forceItalic);
        for (List<Word> line : lines) {
            if (line.isEmpty()) {
                y -= BODY; // línea vacía de fuente
                continue;
            }
            ensureSpace(BODY);
            float x = xStart;
            boolean firstOnLine = true;
            for (Word w : line) {
                if (!firstOnLine && w.spaceBefore())
                    x += PdfLayout.textWidth(w.font(), w.size(), " ");
                firstOnLine = false;
                cs.beginText();
                cs.setFont(w.font(), w.size());
                cs.newLineAtOffset(x, y - w.size());
                cs.showText(w.text());
                cs.endText();
                x += PdfLayout.textWidth(w.font(), w.size(), w.text());
            }
            y -= BODY * 1.4f;
        }
    }

    /**
     * Relleno a codicioso por palabras (cada una con su fuente): parte la
     * línea cuando la siguiente palabra no cabe; un término más ancho que la
     * línea va solo (desborde documentado, igual que pdf create).
     */
    private List<List<Word>> wrapSpans(List<MarkdownSpan> spans, float xStart,
                                       float extraFirst, float size,
                                       boolean forceItalic) throws IOException {
        // Tokeniza conservando los espacios REALES del origen (el flag
        // spaceBefore viaja con la palabra; la puntuación pegada no gana
        // espacio: "negrita" + "," → "negrita,", no "negrita ,").
        List<Word> words = new ArrayList<>();
        boolean spacePending = false;
        for (MarkdownSpan s : spans) {
            PDFont font = fontFor(s, forceItalic);
            StringBuilder tok = new StringBuilder();
            boolean tokSpaceBefore = false;
            String text = map1252(s.text()); // WinAnsi-safe antes de medir/dibujar
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == ' ') {
                    if (tok.length() > 0) {
                        words.add(new Word(tok.toString(), font, size, tokSpaceBefore));
                        tok.setLength(0);
                    }
                    spacePending = true;
                } else {
                    if (tok.length() == 0) tokSpaceBefore = spacePending;
                    spacePending = false;
                    tok.append(c);
                }
            }
            if (tok.length() > 0) {
                words.add(new Word(tok.toString(), font, size, tokSpaceBefore));
                tok.setLength(0);
            }
        }
        float firstBudget = USABLE - (xStart - MARGIN) - extraFirst;
        float restBudget = USABLE - (xStart - MARGIN);
        List<List<Word>> lines = new ArrayList<>();
        List<Word> cur = new ArrayList<>();
        float curW = 0f;
        boolean first = true;
        for (Word w : words) {
            float space = (!cur.isEmpty() && w.spaceBefore())
                ? PdfLayout.textWidth(w.font(), w.size(), " ") : 0f;
            float wordW = PdfLayout.textWidth(w.font(), w.size(), w.text());
            float budget = first ? firstBudget : restBudget;
            if (!cur.isEmpty() && curW + space + wordW > budget) {
                lines.add(cur);
                cur = new ArrayList<>();
                curW = 0f;
                first = false;
                space = 0f;
            }
            cur.add(w);
            curW += space + wordW;
            if (curW > budget && cur.size() == 1) { // término más ancho: va solo
                lines.add(cur);
                cur = new ArrayList<>();
                curW = 0f;
                first = false;
            }
        }
        if (!cur.isEmpty() || lines.isEmpty()) lines.add(cur);
        return lines;
    }

    /** Fuente base 14 según los flags del span (y cursiva forzada). */
    private PDFont fontFor(MarkdownSpan s, boolean forceItalic) {
        boolean italic = s.italic() || forceItalic;
        if (s.mono()) {
            if (s.bold() && italic) return COURIER_BOLD_OBLIQUE;
            if (s.bold()) return COURIER_BOLD;
            if (italic) return COURIER_OBLIQUE;
            return COURIER;
        }
        if (s.bold() && italic) return HELVETICA_BOLD_OBLIQUE;
        if (s.bold()) return HELVETICA_BOLD;
        if (italic) return HELVETICA_OBLIQUE;
        return HELVETICA;
    }

    // ------------------------------------------------------------------
    // Listas
    // ------------------------------------------------------------------

    private void lista(MarkdownBlock.Lista l) throws IOException {
        int n = 0;
        for (List<MarkdownSpan> item : l.items()) {
            n++;
            String bullet = l.ordenada() ? n + "." : "\u2022";
            List<MarkdownSpan> withBullet = new ArrayList<>();
            withBullet.add(MarkdownSpan.plain(bullet + " "));
            withBullet.addAll(item);
            paragraph(withBullet, MARGIN + INDENT, false, 0f);
        }
        spacing();
    }

    // ------------------------------------------------------------------
    // Código
    // ------------------------------------------------------------------

    private void code(MarkdownBlock.Codigo c) throws IOException {
        List<String> lines = Arrays.asList(c.contenido().split("\n", -1));
        if (lines.size() == 1 && lines.get(0).isEmpty()) return; // bloque vacío
        float leading = MONO * 1.4f;
        float x = MARGIN + CODE_INDENT;
        float w = USABLE - 2 * CODE_INDENT;
        for (String line : lines) {
            ensureSpace(MONO);
            // Fondo gris claro (0.94) sobre la línea completa
            cs.setNonStrokingColor(0.94f, 0.94f, 0.94f);
            cs.addRect(x - CODE_PAD, y - leading + 1.5f, w + 2 * CODE_PAD, leading - 1.5f);
            cs.fill();
            cs.setNonStrokingColor(0f, 0f, 0f); // color de texto: negro
            if (!line.isEmpty())
                drawText(COURIER, MONO, x, map1252(line));
            y -= leading;
        }
        spacing();
    }

    // ------------------------------------------------------------------
    // Tabla
    // ------------------------------------------------------------------

    /** Tabla como líneas de texto con celdas unidas por " | " (DEC-M6). */
    private void table(MarkdownBlock.Tabla t) throws IOException {
        if (!t.cabecera().isEmpty())
            paragraph(List.of(new MarkdownSpan(String.join(" | ", t.cabecera()),
                true, false, false)), MARGIN, false, 0f);
        for (List<String> row : t.filas())
            paragraph(List.of(MarkdownSpan.plain(String.join(" | ", row))),
                MARGIN, false, 0f);
        spacing();
    }

    // ------------------------------------------------------------------
    // HR
    // ------------------------------------------------------------------

    private void hr() throws IOException {
        ensureSpace(10f);
        cs.setLineWidth(1f);
        cs.setStrokingColor(new Color(221, 221, 221)); // #ddd
        cs.moveTo(MARGIN, y - 4f);
        cs.lineTo(PAGE_W - MARGIN, y - 4f);
        cs.stroke();
        cs.setLineWidth(0f);
        y -= 10f;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Nueva página cuando la línea siguiente no cabe bajo el margen inferior. */
    private void ensureSpace(float needed) throws IOException {
        if (y - needed * 1.4f < MARGIN) {
            cs.close();
            page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            cs = new PDPageContentStream(doc, page);
            y = PAGE_H - MARGIN;
        }
    }

    /** Espaciado entre bloques. */
    private void spacing() {
        y -= 6f;
    }

    private void drawText(PDFont font, float size, float x, String text) throws IOException {
        if (text.isEmpty()) return;
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y - size);
        cs.showText(text);
        cs.endText();
    }

    private static String joinSpans(List<MarkdownSpan> spans) {
        StringBuilder sb = new StringBuilder();
        for (MarkdownSpan s : spans) sb.append(s.text());
        return sb.toString();
    }

    /** Codificación de las fuentes base 14 no embebidas (WinAnsi = CP1252). */
    private static final Charset CP1252 = Charset.forName("windows-1252");

    /** Equivalentes ASCII de símbolos comunes no representables en WinAnsi. */
    private static final Map<Character, String> UNMAPPABLE = Map.of(
        '\u2190', "<-", '\u2192', "->", '\u2191', "^",  '\u2193', "v",
        '\u21D0', "<=", '\u21D2', ">=", '\u2264', "<=", '\u2265', ">=",
        '\u2260', "!=", '\u2248', "~");

    /**
     * Sanea el texto para WinAnsi: los code points no representables se
     * sustituyen por su equivalente ASCII (ver {@link #UNMAPPABLE}) o por
     * {@code '?'}; evita {@code IllegalArgumentException} de
     * {@code PDType1Font.encode} (fuentes base 14 no embebidas).
     */
    static String map1252(String s) {
        if (s.isEmpty() || cp1252Encodable(s)) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            String ch = s.substring(i, i + Character.charCount(cp));
            sb.append(cp1252Encodable(ch)
                ? ch : UNMAPPABLE.getOrDefault((char) cp, "?"));
            i += Character.charCount(cp);
        }
        return sb.toString();
    }

    /** true si {@code s} se codifica íntegra en CP1252 (encoder en modo REPORT). */
    private static boolean cp1252Encodable(String s) {
        try {
            CP1252.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(s));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}
