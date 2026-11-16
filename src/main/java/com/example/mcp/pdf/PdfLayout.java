package com.example.mcp.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Primitivas de layout PDF compartidas entre {@code pdf create} y
 * {@code markdown to_pdf} (change add-markdown-to-pdf, DEC-M7): reflow por
 * palabras, medición de ancho de texto y guardado atómico (patrón D5 de
 * add-pdf-create: {@code .mcp_tmp} + {@code Files.move REPLACE_EXISTING}).
 */
public final class PdfLayout {

    private PdfLayout() { }

    /**
     * Reflow por palabras (design D2, pdf create): divide el texto en líneas
     * que caben en {@code widthPt}. Un término más ancho que la línea va solo
     * (se desborda sin partirse; los textos de entrada no se rompen).
     */
    public static List<String> wrap(PDFont font, float size, String text, float widthPt)
            throws IOException {
        var out = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        for (String w : text.split(" ")) {
            if (w.isEmpty()) continue;
            String candidate = current.isEmpty() ? w : current + " " + w;
            if (!current.isEmpty() && textWidth(font, size, candidate) > widthPt) {
                out.add(current.toString());
                current = new StringBuilder(w);
            } else {
                current = new StringBuilder(candidate);
            }
        }
        if (current.length() > 0 || out.isEmpty()) out.add(current.toString());
        return out;
    }

    /** Ancho del texto en puntos para la fuente y tamaño dados (getStringWidth/1000). */
    public static float textWidth(PDFont font, float size, String text) throws IOException {
        return font.getStringWidth(text) * size / 1000f;
    }

    /**
     * Guardado atómico: escribe el documento en {@code <destino>.mcp_tmp} en el
     * mismo directorio y lo mueve sobre el destino con {@code REPLACE_EXISTING}
     * (el destino existente se sobrescribe). En fallo borra el temporal: sin
     * residuo y el destino previo queda intacto.
     *
     * @throws IOException si el guardado o el move fallan
     */
    public static void saveAtomic(PDDocument doc, Path dest) throws IOException {
        Path tmp = dest.resolveSibling(dest.getFileName() + ".mcp_tmp");
        boolean moved = false;
        try {
            doc.save(tmp.toFile());
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            moved = true;
        } finally {
            if (!moved) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignore) {
                    // No crítico: el temporal queda como residuo del fallo.
                }
            }
        }
    }
}
