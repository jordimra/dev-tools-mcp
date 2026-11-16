# Design

## Context

`MarkdownTool` (sin dependencias externas) parsea un subconjunto de CommonMark con regex, bloque a bloque (`convertToHtml`: fences, blockquote, hr, tabla, listas, headings, párrafos; inline: `inlineHtml`), pero solo emite HTML/texto plano. `PdfTool.create` ya genera PDFs nativos con PDFBox 3.0.2 (A4, márgenes 50 pt, fuentes base 14, reflow por palabras con `wrapLine`/`fontWidthPt`, guardado atómico `.mcp_tmp` + `REPLACE_EXISTING`, tope de entrada `MAX_CREATE_CHARS` 200 000). PDFBox 3.0.2 ya está en `pom.xml` y en el fat JAR. Ver proposal.md para el porqué y el subconjunto formateado acordado (specs delta `markdown`).

## Goals / Non-Goals

**Goals:**
- Acción `to_pdf` determinista, sin procesos externos y sin dependencias runtime nuevas: reutiliza PDFBox y los primitivos de layout de `pdf create`.
- Subconjunto formateado declarado en la spec: headings (bold + tamaño por nivel), negrita/cursiva/código inline, bloques de código (monoespaciada + fondo), listas, citas, tablas como líneas de texto, hr.
- Sin duplicar el código de layout: los primitivos compartidos se extraen a una clase común sin cambiar el comportamiento de `pdf create` (tests de caracterización existentes lo custodian).

**Non-Goals:**
- Imágenes, hipervínculos, layout de tablas con columnas/bordes, temas (fuentes/márgenes/colores configurables), edición de PDFs. (Ver «Fuera de alcance» en proposal.md.)
- Cambios en `to_html`, `to_text`, `extract_toc`, `extract_links`, `summary` (quirks Q-02/Q-03 congelados intactos).

## Decisions

### DEC-M1 — Motor: PDFBox nativo (decidido por el usuario)
`to_pdf` dibuja el PDF directamente con PDFBox. Alternativas rechazadas:
- **HTML → LibreOffice headless** (reutilizar `to_html` + `soffice --convert-to pdf`): binario externo opcional (sin él, `isError`), calidad dependiente del importador HTML de LibreOffice y duplica el modo de fallo de `pdf convert`; la salida no es determinista entre versiones de LibreOffice.
- **Navegador headless con print-to-PDF** (vía `browser`): la extensión CDP `printToPDF` no pertenece al protocolo W3C que usa `W3cClient`; añade driver y complejidad sin beneficio frente al subconjunto requerido.

### DEC-M2 — Acción en la tool `markdown` existente (no tool nueva)
`tools/list` sigue exponiendo 33 tools; sin delta en `protocolo-mcp`. El `inputSchema` de `markdown` se amplía: `action` enum + `to_pdf`, nueva propiedad `output_path`, y `title` pasa a servir también a `to_pdf` (se actualiza su descripción). Alternativa rechazada: tool nueva `markdown-pdf` (fragmenta la funcionalidad y modifica `protocolo-mcp`).

### DEC-M3 — Modelo de entrada/salida
- Origen: `content` o `path` (patrón existente, reutiliza `MarkdownTool.getMarkdown`; requisito «Origen del contenido» de la spec `markdown` ya lo cubre).
- Destino: `output_path` opcional; sin ella y con entrada por `path` → `carpeta_del_origen/basename.pdf` (patrón de destino por defecto de `pdf convert`). Con entrada solo por `content` y sin `output_path` → `IllegalArgumentException` (→ `isError:true`). Destino existente: sobrescribir.
- `title` opcional → metadatos del documento (PDFBox `DocumentInformation.setTitle`), igual que `pdf create`.

### DEC-M4 — Límite de entrada: 200 000 caracteres
Mismo tope que `pdf create` (`MAX_CREATE_CHARS`), medido sobre el texto Markdown de entrada; por encima, `IllegalArgumentException` (→ `isError`) sin generar nada. Protege el bucle monohilo frente a renderizados largos y mantiene convención del repo (spec `seguridad-y-limites`).

### DEC-M5 — Guardado atómico
Igual que `pdf create` (design D5 de add-pdf-create): escribir a `<destino>.mcp_tmp` en el mismo directorio y `Files.move(..., REPLACE_EXISTING)`; en fallo, borrar el temporal (destino intacto, sin residuo). Reproducible en tests con destino de solo lectura (patrón `PdfCreateAtomicityTest`).

### DEC-M6 — Modelo Markdown→PDF y layout
**Modelo intermedio** (solo para `to_pdf`; `to_html`/`to_text` no se tocan):
- `MarkdownBlock` (tipo: HEADING(nivel), PARRAFO, LISTA(ordenada), CODIGO, CITA, TABLA, HR) + `MarkdownSpan` (texto + flags `bold`/`italic`/`mono`).
- Parser de bloques: extrae a un método propio el mismo reconocimiento de bloques de `convertToHtml` (mismos regex/orden de detección) produciendo `List<MarkdownBlock>`; el parser de inline marca spans (negrita, cursiva, `código`, enlaces→texto plano, imágenes→texto `alt`). Se documenta como subconjunto: la salida PDF no pretende equivaler a `to_html`.
- **Layout** (A4, márgenes 50 pt, como `pdf create`):
  - Headings: `Helvetica-Bold`, tamaño por nivel: h1 18, h2 15, h3 13, h4 12, h5 11, h6 10.5 pt; espaciado adicional antes/después.
  - Párrafos/cuerpo: 11 pt; cada span se dibuja con su fuente base 14 según flags: normal `Helvetica`, bold `Helvetica-Bold`, italic `Helvetica-Oblique`, bold+italic `Helvetica-BoldOblique`, mono `Courier`, mono+bold `Courier-Bold`, mono+italic `Courier-Oblique`, mono+bold+italic `Courier-BoldOblique` (todas base 14: sin embeber fuentes, cero dependencias).
  - Reflow de párrafo mixto: el texto se tokeniza en palabras conservando la fuente de cada palabra y la línea se rellena a codicioso midiendo cada palabra con `getStringWidth` de SU fuente (preciso; el ancho de un término depende de su fuente). Término más ancho que la línea: se dibuja solo, sin partir (comportamiento documentado, igual que `pdf create`).
  - Código: `Courier` 9.5 pt, bloque indentado con fondo gris claro (`addRect` + `fill` a `(0.94, 0.94, 0.94)`, padding 6 pt) sobre todas las líneas del bloque; sin reflow por palabras (líneas literales, sin partir).
  - Listas: indentación 15 pt; viñeta `• ` (ordenada: `n. `); cada item es un párrafo (spans inline activos).
  - Cita: indentación 15 pt y cuerpo en cursiva.
  - Tabla: cada fila como línea de texto (celdas unidas con ` | `), cabecera en bold; la fila separadora no se dibuja. Sin columnas ni bordes (limitación documentada en la spec).
  - HR: línea de 1 pt entre márgenes (color `#ddd`).
  - Imágenes: no se dibujan; su `alt` se emite como span normal.
  - Saltos de página: cuando la línea siguiente no cabe bajo el margen inferior, nueva página (igual que `pdf create`); los bloques de código no se parten a mitad de línea (la línea completa migra a la página siguiente).

### DEC-M7 — Código compartido `com.example.mcp.pdf.PdfLayout`
Nueva clase (paquete nuevo `com.example.mcp.pdf`) con los primitivos hoy privados en `PdfTool`, reutilizados por `pdf create` y `markdown to_pdf`:
- `static List<String> wrap(PDFont font, float size, String text, float widthPt)` (ex `PdfTool.wrapLine`),
- `static float textWidth(PDFont font, float size, String text)` (ex `PdfTool.fontWidthPt`),
- `static void saveAtomic(PDDocument doc, Path dest)` (patrón `.mcp_tmp` + `REPLACE_EXISTING` + limpieza).
`PdfTool.create` se refactoriza a usarlos **sin cambio de comportamiento** (custodiado por `PdfToolCreateTest`/`PdfCreateAtomicityTest`/`PdfToolTest`). Alternativas rechazadas: duplicar ~80 líneas de layout en `MarkdownTool` (mantenimiento doble); capa de abstracción completa de renderizador (sobrediseño para dos consumidores).

## Risks / Trade-offs

- [Fuentes base 14 son WinAnsi: acentos OK, pero símbolos fuera del juego (emojis, `★`, etc.) no renderizan] → Documentado; la alternativa (embeber TTF) exigiría dependencias/recursos nuevos fuera de alcance (build offline). Los tests de caracterización usan solo texto WinAnsi.
- [Equivalencia parcial con `to_html`: la salida PDF es un subconjunto deliberado] → La spec `markdown` declara el subconjunto exacto (requirement «Conversión a PDF (to_pdf)»); el parser de bloques reutiliza la misma detección que `convertToHtml`, minimizando divergencias.
- [El refactor DEC-M7 toca `PdfTool` (código de línea base)] → Es puramente extractivo; los tests de caracterización existentes (`PdfToolTest`, `PdfToolCreateTest`, `PdfCreateAtomicityTest`) son la barrera de regresión y se ejecutan en la misma tarea.
- [Entradas de 200 000 chars bloquean el bucle monohilo durante el render] → Mismo perfil que `pdf create`; el límite (DEC-M4) acota el caso de peor.
- [Test de «texto bold/monoespaciado» vía `extract_text` no ve las fuentes] → Los tests verifican las fuentes inspeccionando los recursos de página (PDResources) con PDFBox (presencia de `Helvetica-Bold`/`Courier`) y el texto completo extraíble; no se depende de la posición X exacta.

## Migration Plan

Cambio aditivo: sin migración de datos ni de protocolo. Despliegue = nuevo fat JAR (`mvn package`). Rollback: revertir el change (el código es autocontenido: acción nueva + `PdfLayout` + refactor extractivo). Verificación tras cada tarea: `mvn test` (línea base + nuevos tests) y smoke `Get-Content req.jsonl -Encoding UTF8 | java -jar target\dev-tools-mcp.jar` (ver `tools/list` con `to_pdf` en el enum de `markdown`).

## Open Questions

Ninguna: el motor (DEC-M1) fue decidido por el usuario; el resto de decisiones no bloquean specs ni tareas.
