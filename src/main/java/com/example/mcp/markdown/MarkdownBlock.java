package com.example.mcp.markdown;

import java.util.List;

/**
 * Bloque de Markdown parseado para el renderizado a PDF (change
 * add-markdown-to-pdf, DEC-M6). Tipos admitidos: HEADING (nivel 1–6),
 * PARRAFO (líneas de spans), LISTA (ordenada/no, items con spans), CODIGO
 * (contenido literal), CITA (líneas con spans), TABLA (celdas literales) y
 * HR (regla horizontal).
 */
public sealed interface MarkdownBlock permits
        MarkdownBlock.Heading, MarkdownBlock.Parrafo, MarkdownBlock.Lista,
        MarkdownBlock.Codigo, MarkdownBlock.Cita, MarkdownBlock.Tabla, MarkdownBlock.Hr {

    /** Heading: nivel (1–6) y texto con estilo inline. */
    record Heading(int nivel, List<MarkdownSpan> spans) implements MarkdownBlock {
        public Heading {
            if (nivel < 1 || nivel > 6)
                throw new IllegalArgumentException("Nivel de heading fuera de rango (1-6): " + nivel);
        }
    }

    /** Párrafo: líneas fuente, cada una una secuencia de spans. */
    record Parrafo(List<List<MarkdownSpan>> lineas) implements MarkdownBlock {
    }

    /** Lista: flag de ordenación e items (cada uno con su estilo inline). */
    record Lista(boolean ordenada, List<List<MarkdownSpan>> items) implements MarkdownBlock {
    }

    /** Bloque de código: contenido literal (líneas unidas con \n, sin procesar). */
    record Codigo(String contenido) implements MarkdownBlock {
    }

    /** Cita: líneas del cuerpo (con estilo inline). */
    record Cita(List<List<MarkdownSpan>> lineas) implements MarkdownBlock {
    }

    /** Tabla: cabecera y filas (celdas literales, separadores ya excluidos). */
    record Tabla(List<String> cabecera, List<List<String>> filas) implements MarkdownBlock {
    }

    /** Regla horizontal. */
    record Hr() implements MarkdownBlock {
    }
}
