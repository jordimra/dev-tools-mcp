# Proposal

## Why

La herramienta `markdown` convierte Markdown a HTML y texto plano, pero no puede producir un PDF: el agente no puede exportar un fichero `.md` a un PDF **formateado** (con headings, negritas, código y listas), no con el texto plano. La vía existente (`pdf convert`) solo acepta documentos Office y exige LibreOffice; no sirve para Markdown.

## What Changes

- Nueva acción `to_pdf` en la tool `markdown` existente: genera un PDF nativo (PDFBox 3.0.2, ya en `pom.xml`) a partir del documento por `content` o `path`. Subconjunto formateado: headings en negrita con tamaño por nivel (h1 18 pt descendiendo a h6 12 pt), negrita/cursiva/código inline con sus fuentes, bloques de código en monoespaciada sobre fondo gris claro, listas indentadas (viñetas `•` y numeradas), citas indentadas en cursiva, tablas como líneas de texto (cabecera en negrita), reglas horizontales dibujadas. **Las imágenes no se dibujan** (solo se emite su texto `alt`) (DEC-M1, decisión de usuario).
- Salida: `output_path` opcional; defecto = carpeta y basename del origen con extensión `.pdf` (con `path`). Con solo `content`, `output_path` es obligatorio. `title` (opcional) se guarda como metadatos del PDF.
- Robustez: guardado atómico (`.mcp_tmp` + `Files.move REPLACE_EXISTING`, patrón `pdf create`, `PdfCreateAtomicityTest`) y entrada limitada a 200 000 caracteres (igual que `pdf create`, DEC-M4/DEC-M5).
- Refactor de preservación: se extraen a una clase compartida `com.example.mcp.pdf.PdfLayout` los primitivos de layout que hoy vive `PdfTool.create` (reflow por palabras, ancho de texto, guardado atómico); `pdf create` mantiene comportamiento idéntico (cubierto por `PdfToolCreateTest`/`PdfCreateAtomicityTest`).
- `seguridad-y-limites`: nuevo requirement de límite de entrada de `markdown to_pdf` (200 000 caracteres).

## Capabilities

### New Capabilities

Ninguna (mejora de la capability existente `markdown`).

### Modified Capabilities

- `markdown`: añade el requirement «Conversión a PDF (`to_pdf`)» y el de destino/límites de salida.
- `seguridad-y-limites`: añade el requirement «Límite de entrada de la herramienta `markdown` (`to_pdf`)».

`pdf` y `protocolo-mcp` NO se modifican: no hay tool nueva (siguen 33 tools en `tools/list`) y ningún requirement de `pdf` cambia (la generación nativa ya estaba declarada por `create`). Los quirks congelados Q-02 y Q-03 (`to_text`, `extract_toc`/`to_html`) no se tocan.

## Fuera de alcance

- Dibujo de imágenes o hipervínculos dentro del PDF; layout avanzado de tablas (bordes, anchos de columna); temas/estilos CSS (fuentes, márgenes, colores); varios ficheros de entrada por llamada; edición de PDFs existentes; conversión PDF a otros formatos.
- No se modifica ninguna acción existente ni sus quirks congelados.

## Impact

- Código: `MarkdownTool` (nueva acción + modelo de bloques Markdown→PDF), nueva clase compartida `com.example.mcp.pdf.PdfLayout`, refactor mínimo de `PdfTool` (extracción de primitivos, sin cambio de comportamiento). `pom.xml` inalterado: sin dependencias runtime nuevas (PDFBox 3.0.2 ya presente; build offline).
- Specs: deltas `specs/markdown/spec.md` y `specs/seguridad-y-limites/spec.md`.
- Protocolo: sin cambios (la tool `markdown` ya está registrada; su `inputSchema` se amplía con `to_pdf` y `output_path`).
- Tests: JUnit 5 (round-trip con `pdf extract_text` sobre el PDF generado, tipos de fuente, destino por defecto, atomo-idad, límite de entrada); fixtures sintéticos en `@TempDir`; sin red.
