# Tasks

## 1. Código compartido de layout PDF (DEC-M7)

- [x] 1.1 Crear `com.example.mcp.pdf.PdfLayout` con `wrap(font,size,text,widthPt)`, `textWidth(font,size,text)` y `saveAtomic(PDDocument,Path)` (patrón `.mcp_tmp` + `REPLACE_EXISTING` + limpieza), extraídos de `PdfTool`; refactorizar `PdfTool.create` a usarlos sin cambio de comportamiento. Verificación: `PdfLayoutTest` nuevo (wrap: término más ancho que la línea, texto vacío; textWidth: proporcionalidad; saveAtomic: destino existente se reescribe y en fallo no queda `.mcp_tmp`) + `mvn test` verde con `PdfToolTest`, `PdfToolCreateTest` y `PdfCreateAtomicityTest` sin modificaciones (regresión del comportamiento de `pdf create`).

## 2. Modelo Markdown→PDF (DEC-M6)

- [x] 2.1 Implementar el modelo `MarkdownBlock` (HEADING(nivel), PARRAFO, LISTA(ordenada), CODIGO, CITA, TABLA, HR) y `MarkdownSpan` (texto + flags bold/italic/mono) con su parser de bloques (misma detección y orden de `MarkdownTool.convertToHtml`) y parser de inline (negrita, cursiva, `código`, enlaces→texto, imágenes→`alt`). Verificación: `MarkdownPdfModelTest` (JUnit 5, fixtures sintéticos) que cubre: headings h1–h6, párrafo con bold/italic/mono y combinaciones, lista ordenada/no ordenada, cita, tabla, hr, bloque de código con fence ` ``` ` y `~~~`, enlace e imagen (span `alt`), y un documento vacío.

## 3. Acción `to_pdf` (DEC-M2/M3/M4/M5)

- [x] 3.1 Añadir la acción `to_pdf` a `MarkdownTool`: `inputSchema` (enum ampliado, `output_path`, `title` también para `to_pdf`, descripción actualizada), origen `content`/`path` (reutiliza `getMarkdown`), destino (`output_path` o carpeta+basename+`.pdf`; solo `content` sin `output_path` → error), límite 200 000 caracteres (error indicando el tope) y guardado vía `PdfLayout.saveAtomic`. Verificación: `MarkdownToolToPdfTest` — PDF generado legible por PDFBox; `title` en metadatos; destino por defecto `doc.pdf` junto a `doc.md`; `content` sin `output_path` → `IllegalArgumentException` con el parámetro faltante; documento >200 000 chars → error con el tope; destino de solo lectura → error sin residuo `.mcp_tmp` y original intacto; destino existente → sobrescrito.
- [x] 3.2 Implementar el renderizado formateado (A4, márgenes 50 pt): headings `Helvetica-Bold` por nivel (18/15/13/12/11/10.5) con espaciado; párrafos 11 pt con reflow por palabras midiendo cada palabra con su fuente (spans bold/italic/mono y combinaciones → fuentes base 14 de DEC-M6); bloques de código `Courier` 9.5 pt sobre fondo gris claro sin partir líneas; listas indentadas (`• ` / `n. `); cita indentada en cursiva; tabla como líneas `|` con cabecera bold; hr como línea de 1 pt; saltos de página migrando la línea completa. Verificación: `MarkdownToolToPdfTest` — `PDFTextStripper` extrae el texto completo del fixture (sin pérdida); los recursos de la página incluyen `Helvetica-Bold` y `Courier`; el fixture multi-página produce >1 página con todo el texto; heading y cuerpo usan tamaños distintos (tamaño de fuente en el recurso o ancho medido).
- [x] 3.3 Actualizar la tabla de acciones del `README.md` (fila `markdown`: añadir `to_pdf` y su parámetro `output_path`). Verificación: el README refleja la firma de la acción y `git diff` limita el cambio a la tabla.

## 4. Integración y smoke

- [x] 4.1 Test de integración round-trip: documento MD sintético → `markdown to_pdf` → `pdf extract_text` sobre el PDF generado (`@TempDir`, sin red). Verificación: el texto del documento se recupera completo en la extracción y el test pasa con `mvn test`.
- [x] 4.2 Smoke del servidor empaquetado: `mvn package` y, vía `req.jsonl` → `java -jar target\dev-tools-mcp.jar`, `tools/list` muestra `to_pdf` en el enum de `markdown` (33 tools) y una `tools/call` de `markdown to_pdf` genera el PDF en el disco. Verificación: la respuesta JSON-RPC de `tools/call` indica éxito con la ruta y el fichero existe y es legible por `pdf extract_text`.
- [x] 4.3 Regresión global: `mvn test` completo verde (línea base + nuevos tests) y `openspec validate "add-markdown-to-pdf"` sin errores. Verificación: salida de ambos comandos sin fallos.
