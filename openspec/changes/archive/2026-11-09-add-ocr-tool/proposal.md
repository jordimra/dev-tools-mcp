# Proposal

## Why

El servidor expone 25 herramientas pero no OCR: no existe forma de extraer texto de imágenes ni de PDFs escaneados sin capa de texto. `PdfTool` ya detecta ese caso y sugiere «considera usar OCR externo» (diagnóstico §2.8; `PdfTool.java:177,402`), pero esa herramienta no existe. Este cambio añade la herramienta `ocr` sobre **FastOCR** (`andrestubbe/FastOCR`), motor OCR nativo Java/JVM (JNI sobre `Windows.Media.Ocr`), para cubrir reconocimiento óptico de caracteres en imágenes y PDFs.

## What Changes

- **Nueva herramienta `ocr`** (clase `OcrTool implements Tool`, registro en `Main.java`) con tres acciones:
  - `image`: OCR de un fichero de imagen → texto reconocido.
  - `pdf`: OCR de un PDF (página o rango) → texto; cada página se renderiza a `BufferedImage` con **PDFBox (dependencia ya presente)** y se aplica FastOCR.
  - `available`: diagnóstico de disponibilidad del motor y de los paquetes de idioma instalados.
- **Nueva dependencia de RUNTIME:** `com.github.andrestubbe:FastOCR:0.1.2` (JitPack, MIT, Java 17+, DLL nativa embebida en el JAR) + repositorio JitPack en `pom.xml`. Se justifica explícitamente en design.
- **Límite de salida** `max_chars` (100 000 por defecto) y manejo claro de motor no disponible / SO no soportado / paquete de idioma ausente (respuesta `isError`, patrón de `registry`).
- **Impacto en la restricción de build:** FastOCR no está en el repositorio Maven local; se precachea el artefacto con una resolución online única para que `mvn -o package` sea offline (ver design D1; decisión aprobada por el usuario 2026-11-08).

## Capabilities

### New Capabilities
- `ocr`: reconocimiento óptico de caracteres (OCR) sobre imágenes y PDFs, expuesto como herramienta `ocr`; motor nativo Java/JVM (FastOCR), Windows-first, salida acotada y `isError` claro ante motor/SO/idioma no disponibles.

### Modified Capabilities
- `protocolo-mcp`: el requirement «Enumeración de herramientas» pasa de 25 a 26 herramientas (se añade `ocr` al listado).
- `seguridad-y-limites`: se añade un requirement de límite de salida para `ocr` (100 000 caracteres), siguiendo la convención de añadir requirements por lote de herramientas.

## Fuera de alcance

- Exportación de geometría por palabra (bounding boxes) y confianza por token: solo texto reconocido (posible follow-up).
- OCR en Linux/macOS: FastOCR 0.1.x es Windows 10/11 x86_64 (resto «Planned»); se mantiene Windows-first.
- Allow-lists, sandboxes ni restricciones de rutas: se conserva el alcance DEC-4.
- Otros formatos (Word/Excel) y OCR en streaming de pantalla/vídeo.
- No toca quirks congelados ni los defectos D-01/D-02 (ya resueltos en el cambio archivado `add-tool-suite`).

## Impact

- **Nuevo:** `OcrTool.java` en `com.example.mcp.tools`; registro en `Main.java`; dependencia FastOCR + repositorio JitPack en `pom.xml`; tests JUnit 5 (`OcrToolTest`) con fixtures sintéticos (imagen renderizada vía Java2D y PDF sin texto) en `@TempDir`, sin red y sin datos reales.
- **Modificado:** `pom.xml` (dependencia de runtime + repositorio), specs `protocolo-mcp` y `seguridad-y-limites`.
- **Canal de protocolo:** sin cambios; stdout solo JSON-RPC, logs en stderr. El motor FastOCR (JNI + DLL nativa) corre dentro del JVM del servidor, no como proceso externo.
