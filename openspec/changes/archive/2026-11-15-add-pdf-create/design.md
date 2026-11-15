# Design

## Context

- `PdfTool` (tool `pdf`) es de solo lectura: acciones `extract_text`, `extract_page`, `info`, `list_pages`, `search`, `compare` (spec `pdf`, requirement "Solo lectura"). `word` y `excel` tienen `create` que produce documentos con guardado atómico (`.mcp_tmp` + `Files.move REPLACE_EXISTING`; `WordSaveAtomicityTest`, `ExcelSaveAtomicityTest`).
- `org.apache.pdfbox:pdfbox:3.0.2` ya está en `pom.xml` y soporta escritura de PDF nativa (`PDDocument.save`, `PDPage`, fuentes base 14): `create` no añade dependencias.
- Patrón de delegación a motor externo ya existe: `ocr` (`OcrTool`) delega en Tesseract, sondea con `--version` (10 s), expone `available` y sin motor responde `isError` claro. `ExternalProcess.run(argv, timeoutMs, workDir)` ejecuta argv por lista (sin shell: sin inyección por argumentos), con timeout y `destroyForcibly()`, y captura stdout/stderr por separado en UTF-8 (no escribe en `System.out`).
- Arquitectura: `Main → McpServerFactory → StdioProtocolGuard → SDK mcp-core 2.1.0 → ToolAdapter → Tool`; `ToolAdapter` convierte las excepciones de la tool en `isError`. stdout es exclusivo del protocolo; logs solo a stderr.

## Goals / Non-Goals

**Goals:**
- Generación de PDF en la tool `pdf` existente: `create` (nativa, siempre disponible) y `convert` (Office a PDF, convertidor externo opcional), más `available`.
- Reutilizar patrones de proyecto: motor externo (`ocr`), guardado atómico (`.mcp_tmp`), `ExternalProcess` (timeout, argv por lista).
- Cero dependencias Java nuevas; `pom.xml` inalterado (build offline).

**Non-Goals:**
- Tablas complejas o diseño avanzado; edición de PDFs existentes; conversión de PDF a otros formatos; OCR; formatos no Office (odt/odp/pptx); varios ficheros de entrada por llamada.

## Decisions

### D1: una sola tool `pdf` para la generación (DEC-P1)

Las tres acciones viven en `PdfTool`, no en `word`/`excel` (acción `export`) ni en una tool nueva.

- Coherencia "una tool por dominio": 31 tools, una clase por dominio; el artefacto PDF lo posee la tool `pdf` (ahí es donde se leen los PDFs).
- Precedente `ocr`: centraliza la extracción en vez de duplicarla por formato (la acción `ocr pdf` en lugar de duplicar OCR en `pdf`); el mismo criterio: la conversión a PDF pertenece al dueño del PDF.
- Evita duplicar detección del convertidor, timeouts, guardado atómico y manejo de errores en dos o tres tools.
- Un solo delta de spec (`pdf`) en lugar de dos (`word` + `excel`).

Alternativas rechazadas: (a) `export` en `word`/`excel`: duplica la pila `soffice` y reparte el artefacto PDF entre tres tools; (b) tool nueva `pdf-export`: una tool adicional para un único artefacto, infla la superficie de 31 tools.

### D2: modelo de entrada de `create` (DEC-P2)

- Parámetros: `output_path` (obligatorio), `title` (opcional; se guarda como metadatos vía `PDDocumentInformation.setTitle`) y `sections`: array de objetos con `heading` (string opcional) y `lines` (array de strings obligatorio, no vacío). Modelo estructurado (sin convenciones textuales tipo marcador de encabezado): parsing sin ambigüedad; varias páginas surgen de forma natural del reflow de líneas.
- Layout mínimo viable: A4 (`PDRectangle.A4`), fuentes base 14 Helvetica (título 18 pt, `heading` 14 pt, cuerpo 11 pt), márgenes 50 pt; reflow por palabras midiendo anchos con `PDFont.getStringWidth`; salto de página cuando el cursor supera la altura útil.
- Límites de sanidad: entrada total ≤ 200 000 caracteres (por encima, `isError`); `sections` vacío o `lines` vacío: `isError`.

### D3: `convert` (DEC-P3)

- Extensiones aceptadas: `.docx`, `.xlsx`, `.doc`, `.xls`: los formatos que el proyecto ya gestiona con POI (`word`/`excel` leen y escriben esos formatos). Rechazadas odt/odp/pptx: fuera de alcance y sin cobertura POI en el proyecto.
- Destino: parámetro `output` opcional. Defecto: misma carpeta que el origen y mismo basename con extensión `.pdf` (correspondencia origen a destino predecible; idéntico al comportamiento nativo de `--convert-to` de LibreOffice). Rechazado el patrón de defecto de `browser screenshot` (nombre con marca temporal junto al directorio de trabajo): ese patrón sirve para artefactos efímeros sin origen; aquí la relación 1:1 con el origen es lo esperable.
- Timeout: `timeout_ms`, defecto 30 000, máximo 120 000 (precedentes: shell 30/300 s, browser 30/120 s; la conversión es CPU-local y el tope de 120 s es coherente con el límite del motor OCR). Valor por encima del máximo: `isError` (no se arranca el proceso).
- Ejecución: `ExternalProcess.run(List.of("soffice", "--headless", "--convert-to", "pdf", "--outdir", tmpDir, origen), timeoutMs, null)`. En Windows, `soffice` se resuelve a `soffice.exe` por PATH vía `ExternalProcess.resolve`. `--outdir` apunta a un directorio temporal propio (limpieza en `finally`); el PDF resultante se mueve de forma atómica al destino (D5).
### D4: detección del convertidor y `available` (patrón `ocr`)

- Sondeo: `soffice --version` vía `ExternalProcess` con timeout de 10 s (igual que `PROBE_TIMEOUT_S` de `OcrTool`); éxito equivale a disponible.
- Seama de test: campo `static volatile` package-private que sustituye la ejecución del proceso (patrón `OcrTool.ocrRunner`), para tests sin LibreOffice instalado (fixtures en `@TempDir`, sin red).
- `available`: sin LibreOffice responde `isError` con instrucción clara ("instale LibreOffice y asegúrese de que `soffice` esté en el PATH; `create` vía PDFBox sigue disponible"); con él, informa disponible para `create` (PDFBox embebido) y `convert` (LibreOffice). Misma semántica que `ocr`: `isError` sin motor, sin excepciones no controladas.
- `convert` sin convertidor: `isError` con el mismo mensaje; no se arranca ningún proceso.

### D5: guardado atómico y sobreescritura (DEC-P5)

- Patrón `WordSaveAtomicityTest`/`ExcelSaveAtomicityTest`: escribir a `<destino>.mcp_tmp` en el mismo directorio (mismo volumen: el rename es atómico), `Files.move(..., REPLACE_EXISTING)`; si falla, se limpia el temporal (`finally`) y el destino queda intacto (atomo: todo o nada).
- `create`: `PDDocument.save` sobre `<output_path>.mcp_tmp` y `Files.move` al destino final.
- `convert`: LibreOffice escribe en `--outdir` temporal; el PDF resultante se mueve a `<destino>.mcp_tmp` y `Files.move` al destino (el `outdir` se limpia siempre en `finally`). El PDF se identifica como el único `.pdf` nuevo del `outdir` (no se confía a ciegas en el nombre generado).
- Destino existente: **sobrescribir** (`REPLACE_EXISTING`), coherente con `file move`/`file copy` (`FileTool` usa `REPLACE_EXISTING` en ambas). Rechazada la alternativa "error si existe": rompería la re-ejecución idempotente de la misma llamada.

### D6: seguridad, riesgo documentado (DEC-4)

- `convert` ejecuta un proceso externo (LibreOffice) con los permisos del usuario del servidor: puede leer y escribir rutas arbitrarias. Misma clase de riesgo documentado que `shell` y `ocr` (Tesseract); sin sandbox ni allow-lists: riesgo aceptado explícito para desarrollo local (DEC-4, config del proyecto).
- Sin inyección de argumentos: argv por lista en `ExternalProcess` (sin `cmd /c` sobre datos del usuario); `path` y `output` viajan como argumentos únicos.
- El requirement "Alcance de desarrollo local" de `seguridad-y-limites` NO se extiende a `pdf`: el precedente `ocr` (que también ejecuta procesos externos) no se enumera allí; el riesgo queda documentado en este diseño y en la propuesta, sin cambio de alcance (no se añade sandbox ni allow-list).

### D7: impacto en el bucle monohilo y stdout/stderr

- `convert` bloquea el bucle monohilo hasta 120 s en el peor caso: misma clase de impacto que `shell` (300 s) y `ocr` (120 s); se acepta (bucle secuencial bloqueante es línea base: spec `seguridad-y-limites`, "Procesamiento secuencial"); no se introduce asincronía.
- stdout: no se añade ninguna salida; el stdout/stderr de LibreOffice lo captura `ExternalProcess` (no contamina el canal del protocolo). Registros, si los hay, solo a stderr.
- Sin hilos nuevos: `ExternalProcess` usa el common pool únicamente para leer las salidas del proceso (comportamiento existente).

## Risks / Trade-offs

- **LibreOffice ausente** (p. ej. en CI): `convert` y `available` responden `isError` con la instrucción; `create` no se ve afectada (no depende de binarios). Los tests usan un stub del convertidor, nunca el binario real (sin red, build offline).
- **Nombre de salida de soffice no garantizado**: la implementación identifica el PDF por el único `.pdf` nuevo del `outdir` (D5) en lugar de construir el nombre esperado.
- **Bloqueo de 120 s** en el bucle monohilo: una conversión larga demora otras peticiones (aceptado; mismo trade-off que shell/OCR).
- **Sobreescritura silenciosa** de un PDF existente en el destino (documentado; coherente con `file move/copy`).
- **Build**: sin cambios en `pom.xml` y sin fetches nuevas; si el repo local no tuviera PDFBox 3.0.2 (no es el caso, ya es dependencia del build), no habría forma de degradar `create` sin romper la paridad.