# Proposal

## Why

La tool `pdf` es de solo lectura (requirement "Solo lectura" de `openspec/specs/pdf/spec.md`; `PdfTool` expone solo `extract_text`, `extract_page`, `info`, `list_pages`, `search` y `compare`), mientras `word` y `excel` tienen la acción `create` que produce documentos (README; `WordSaveAtomicityTest`/`ExcelSaveAtomicityTest`). El agente no puede producir PDFs: ni generación nativa ni conversión Office a PDF. Este cambio cierra la brecha de paridad.

## What Changes

- **Cambio de línea base (expreso)**: el requirement "Solo lectura" de la spec `pdf` se MODIFICA: la tool deja de ser estrictamente de solo lectura; la escritura queda restringida a las acciones nuevas `create` y `convert` y a sus reglas. Los requirements de lectura existentes no se tocan.
- Nueva acción `create` (tool `pdf` existente): PDF nativo desde texto estructurado con PDFBox 3.0.2 (ya en `pom.xml`; soporta escritura; cero dependencias nuevas).
- Nueva acción `convert`: documento Office (`.docx`, `.xlsx`, `.doc`, `.xls`) a PDF con LibreOffice headless (`soffice --headless --convert-to pdf`), binario externo OPCIONAL, siguiendo el patrón de `ocr` (Tesseract; `OcrTool`, spec `ocr` requirement "Disponibilidad del motor").
- Nueva acción `available`: disponibilidad de PDFBox (`create`) y del convertidor LibreOffice (`convert`).
- Robustez: guardado atómico (patrón `.mcp_tmp` + `Files.move`, `WordSaveAtomicityTest`); destino existente: sobrescribir (coherente con `file move/copy`: `FileTool` usa `REPLACE_EXISTING`); fallo de conversión: `isError` con mensaje del convertidor acotado; convertidor ausente: `isError` claro indicando qué instalar.
- `seguridad-y-limites`: nuevo requirement de límite temporal de la conversión (patrón "Límite temporal del motor OCR").

## Capabilities

### New Capabilities

Ninguna (mejora de la capability existente `pdf`).

### Modified Capabilities

- `pdf`: añade requirements de `create`, `convert` y `available`; MODIFICA "Solo lectura".
- `seguridad-y-limites`: añade "Límite temporal de la conversión PDF".

`protocolo-mcp` NO se modifica: no hay tool nueva (siguen 31 tools); solo se amplían las acciones de `pdf`.

## Fuera de alcance

- PDFs con tablas complejas o diseño avanzado; edición de PDFs existentes; conversión de PDF a otros formatos; OCR; formatos Office distintos de los cuatro citados (odt/odp/pptx); varios ficheros de entrada en una llamada.

## Impact

- Código: `PdfTool` (acciones nuevas); reutiliza `ExternalProcess` (argv por lista + timeout). Sin dependencias Java nuevas (PDFBox 3.0.2 ya en `pom.xml`; LibreOffice es binario opcional, como Tesseract en `ocr`); `pom.xml` inalterado (build offline).
- Specs: deltas `specs/pdf/spec.md` y `specs/seguridad-y-limites/spec.md`.
- Protocolo: sin cambios (misma tool `pdf`; `inputSchema` ampliado).
- Seguridad (DEC-4): `convert` ejecuta un proceso externo con permisos del usuario (misma clase de riesgo que `shell`/`ocr`); sin sandbox.
- Tests: JUnit 5 en `src/test/java/com/example/mcp/tools/`; fixtures sintéticos en `@TempDir`; sin red (convertidor probado con stub local).