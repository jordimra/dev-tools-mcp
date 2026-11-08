# Design

## Context

Servidor MCP tools-only sobre stdio, Java 21, arquitectura `Main → McpServer → Tool + JsonUtil` (JSON-RPC 2.0 a mano). Cada tool es una clase en `com.example.mcp.tools` con dispatch por `action` (patrón `PdfTool`, `ExcelTool`), límites de salida por herramienta y errores como `isError:true`. Bucle monohilo y síncrono; stdout exclusivo del protocolo, logs a stderr; UTF-8 forzado. `PdfTool` (PDFBox 3.0.2, ya dependencia) extrae la capa de texto pero, para PDFs escaneados, sugiere «usar OCR externo» (diagnóstico §2.8), que no existe. Ver proposal.md para el porqué y las specs para el comportamiento requerido.

Restricciones duras que condicionan el diseño: no añadir dependencias de RUNTIME nuevas sin justificación; build offline (solo dependencias del repo Maven local); tests JUnit 5 con fixtures sintéticos en `@TempDir`, sin red, sin datos reales; el motor debe correr dentro del JVM (el usuario eligió «OCR puro Java/JVM»).

## Goals / Non-Goals

**Goals:**
- Nueva herramienta `ocr` (`OcrTool implements Tool`) con acciones `image`, `pdf` y `available`, siguiendo el contrato `Tool` y las convenciones existentes (dispatch por `action`, límites de salida, `isError` con mensajes claros, UTF-8, solo lectura).
- OCR de imágenes (directo) y de PDFs (renderizando cada página a `BufferedImage` con PDFBox, ya presente) mediante FastOCR.
- Fallas de motor/SO/idioma/devolución como `isError:true` claro, sin interrumpir el proceso del servidor.
- Tests JUnit 5 que dejen `mvn test` verde en cualquier máquina (caminos de error testables sin motor; OCR positivo guardado por disponibilidad).

**Non-Goals:**
- Exportar geometría por palabra (bounding boxes) ni confianza por token: solo texto reconocido (follow-up).
- OCR en Linux/macOS (FastOCR 0.1.x es Windows 10/11 x86_64).
- Allow-lists, sandboxes ni restricciones de rutas (se mantiene DEC-4).
- Cambios de protocolo, de `McpServer` o de `JsonUtil`.

## Decisions

### D1 — Nueva dependencia de runtime: FastOCR (JitPack) + build offline
Se añade `com.github.andrestubbe:FastOCR:0.1.2` (MIT, Java 17+, empaqueta su DLL nativa en el JAR) y el repositorio JitPack en `pom.xml`. **Justificación (requisito del config):** es la única vía para obtener OCR local en Java/JVM sin binario de Tesseract, sin `traineddata` de 50 MB+ y sin API en la nube (el usuario exigió FastOCR y «muy liviana»). PDFBox ya está presente para el paso PDF→imagen.
**Alternativas descartadas:** (a) delegar en Python/RapidOCR vía `ExternalProcess` (el usuario rechazó «OCR puro Java/JVM»); (b) Tess4J/Tesseract (binario del sistema + traineddata, más peso, fuera del enfoque pedido); (c) OCR en la nube (no offline, API key, contradice «liviana»/local).
**Build offline:** FastOCR no está en el repositorio Maven local. Plan: declarar `<repositories>` (JitPack) y resolver la dependencia una vez (requiere red) para que quede en el repo local (`~/.m2`), de modo que `mvn -o package` subsiguiente sea offline.
**Decisión aprobada por el usuario (2026-11-08, tarea 1.1):** precachear en el repo Maven local — resolución online única y documentada; la restricción «build offline / solo dependencias del repo local» se mantiene. No se relaja la restricción. Verificar con `mvn -o package` tras el caché.

### D2 — PDF → imagen → OCR
FastOCR lee imágenes (`File`, `BufferedImage`, `String` path), no PDF. Para `pdf`: `Loader.loadPDF(file)` → `new PDFRenderer(doc).renderImageWithDPI(page, dpi)` → `BufferedImage` → `ocr.read(bufferedImage)` por página. `dpi` por defecto 300; rango `page_from`/`page_to` (1-based); `checkNotEncrypted` (patrón `PdfTool`); `max_chars` global sobre el texto concatenado.
**Alternativa descartada:** conversor externo (pdftoppm) → binario del sistema, fuera del enfoque Java/JVM.

### D3 — Ciclo de vida del motor y bucle monohilo
Por llamada: `new FastOCR(lang)` … `read(…)` … `close()` en `finally`. El init es barato (README: ~1 M ops/s, 10–50 ms) y el bucle es monohilo/síncrono, así que no se mantiene estado compartido ni cache por idioma (evita thread-safety del motor nativo). La acción `available` usa `isOcrAvailable()` y `getSupportedLanguages()`.
Carga de la DLL nativa (JNI): si falla (SO no soportado, DLL ausente, pack de idioma no instalado), se captura el `Throwable` y se devuelve `isError:true` con mensaje claro (patrón `registry`), sin que la excepción mate el proceso (R-05).
stdout/stderr: `OcrTool` no escribe en `System.out`; solo `McpServer` emite JSON-RPC. Logs de la herramienta a stderr.

### D4 — Portabilidad y idioma
FastOCR 0.1.x es Windows 10/11 x86_64 (JNI + `Windows.Media.Ocr`). En otro SO, la carga de la DLL fallará → `isError` «SO no soportado» (coherente con `registry` «Portabilidad» y Windows-first). `lang` opcional con default `en`; para español, `lang:"es"` y el paquete de idioma de Windows instalado (`getSupportedLanguages()` lo refleja).

### D5 — Tests
- **Testables sin motor (siempre verde):** validación de entradas (ruta inexistente → `isError` con la ruta; entrada no imagen → `isError`; `page_from`/`page_to` fuera de rango → `isError` con el total; `inputSchema` solo expone `image`/`pdf`/`available`), y `available` (reporta estado sin lanzar excepción no controlada aunque el motor no cargue).
- **OCR positivo:** `@EnabledOnOs(OS.WINDOWS)` + guardado por `isOcrAvailable()` (`assumeTrue`): imagen sintética renderizada con Java2D (texto conocido, alta resolución) y PDF sintético; asserts tolerantes (substring), no exactos, porque el OCR es no determinista y depende del pack de idioma. Si no hay motor/Windows, el test se salta, no falla.

## Risks / Trade-offs

- [Build offline: FastOCR no está en el repo Maven local] → D1: declarar JitPack y precachear el artefacto una vez para que `mvn -o package` posterior sea offline; decisión aprobada por el usuario (2026-11-08).
- [Fat JAR crece (clases + DLL nativa)] → crecimiento moderado; la DLL es de tamaño acotado; se verifica el peso en el build.
- [Fallo de carga JNI (SO no soportado o pack de idioma ausente)] → D3/D4: capturar `Throwable` → `isError` claro; tests de error paths.
- [OCR no determinista y dependiente del pack de idioma] → D5: asserts tolerantes + tests de OCR guardados por disponibilidad; la verificación del texto real queda en smoke manual (`[APROBACIÓN]`).
- [Bucle monohilo: OCR multi-página bloquea el servidor] → aceptado (misma semántica que `shell`/`maven`); se acota con `page_from`/`page_to` y `max_chars`.
- [Salida nativa/logs contaminen stdout] → D3: `OcrTool` no escribe en `System.out`; se verifica en smoke que stdout solo contiene JSON-RPC.

## Migration Plan

Sin datos ni estado que migrar. Despliegue: `mvn package` genera el nuevo `target/mcp-server.jar` con FastOCR y su DLL; los clientes MCP no necesitan cambios (`tools/call`, misma semántica de errores). Rollback: restaurar el JAR anterior; la herramienta `ocr` desaparece y las 25 existentes quedan intactas. Sin impacto en el protocolo ni en las herramientas ya presentes.

## Open Questions

1. Idioma por defecto: `en` (seguro, pack casi siempre presente) o `es` (idioma del usuario, requiere pack de Windows instalado). Se decide en implementación según disponibilidad del pack; la spec deja `lang` opcional.
2. `dpi` por defecto para PDF (300): ajustar en smoke si el OCR pierde precisión en baja resolución.
