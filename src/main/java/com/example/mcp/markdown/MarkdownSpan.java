package com.example.mcp.markdown;

/**
 * Fragmento de texto con estilo inline (change add-markdown-to-pdf, DEC-M6):
 * flags de negrita, cursiva y código monoespaciado. El texto no puede estar
 * vacío (los parsers descarten los vacíos).
 */
public record MarkdownSpan(String text, boolean bold, boolean italic, boolean mono) {

    public MarkdownSpan {
        if (text == null || text.isEmpty())
            throw new IllegalArgumentException("MarkdownSpan no admite texto vacío");
    }

    /** Span sin estilo. */
    public static MarkdownSpan plain(String text) {
        return new MarkdownSpan(text, false, false, false);
    }
}
