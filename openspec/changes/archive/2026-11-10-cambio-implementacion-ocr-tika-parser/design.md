# Design

## Context

Servidor MCP tools-only sobre stdio, Java 21, arquitectura `Main → McpServer → Tool + JsonUtil` (JSON-RPC 2.0 a mano). Cada tool es una clase en `com.example.mcp.tools` con dispatch por `action`, límites de salida por herramienta y errores como `isError:true`. Bucle monohilo y síncrono; stdout exclusivo del protocolo, logs a stderr; UTF-8 forzado.

El cambio sustituye el motor OCR de `OcrTool`: de FastOCR (`com.github.andrestubbe:FastOCR:0.1.2`, JitPack, JNI sobre `Windows.Media.Ocr`, Windows-only, DLL nativa embebida) a Apache Tika Parser OCR 3.3.0 (`org.apache.tika:tika-parser-ocr`, Maven Central), que delega en un motor OCR externo (ej. Tesseract) cuando está disponible. La herramienta `ocr` ya existe (`OcrTool.java`, registrada en `Main.java`, línea 59); este diseño describe cómo reescribir su implementación interna sin cambiar el contrato `Tool` ni la superficie de protocolo. Ver proposal.md (por qué y qué) y specs/ocr/spec.md (requisitos de comportamiento).

Restricciones duras del config que condicionan el diseño: no añadir dependencias de RUNTIME nuevas sin justificación explícita; build offline obligatorio (solo dependencias del repositorio Maven local); tests JUnit 5 con fixtures sintéticos en `@TempDir`, sin red, sin datos reales; stdout solo JSON-RPC, logs a stderr.

## Goals / Non-Goals

**Goals:**
- Reescribir `OcrTool` sobre Apache Tika Parser OCR 3.3.0 manteniendo el mismo contrato `Tool` (name `ocr`, acciones `image`/`pdf`/`available`, `inputSchema` igual, salida acotada por `max_chars`, errores `isError:true`, solo lectura).
- Sustituir la dependencia FastOCR (JitPack) por Tika Parser OCR 3.3.0 en `pom.xml`, eliminando el repositorio JitPack.
- Que `mvn -o package` (build offline) siga siendo exitoso con Tika Parser OCR resuelto del repositorio Maven local.
- Mantener el comportamiento observable de `ocr` según la spec `ocr` (texto reconocido, `max_chars` 100 000, `available`, `isError` claro, SO/idioma no soportados → `isError`).

**Non-Goals:**
- Cambiar el nombre, las acciones o el `inputSchema` de la herramienta `ocr`.
- Cambiar `Main.java`, `McpServer.java` o `JsonUtil.java` (la herramienta ya está registrada).
- Añadir allow-lists, sandboxes ni restricciones de rutas (DEC-4 se conserva).
- Soportar OCR en SO donde Tika Parser OCR no tenga motor delegado disponible: `available` reporta no disponible y `image`/`pdf` devuelven `isError`.

## Decisions

### D1 — Nueva dependencia de runtime: Apache Tika Parser OCR 3.3.0

Se añade `org.apache.tika:tika-parser-ocr:3.3.0` (Apache 2.0, Maven Central) y se elimina `com.github.andrestubbe:FastOCR:0.1.2` (JitPack) junto con su repositorio. **Justificación (requisito del config):** el usuario pide explícitamente la librería Tika Parser OCR 3.3.0; es de Apache (licencia Apache 2.0), multiparada y parte del ecosistema Apache ya presente en el proyecto (PDFBox, POI), lo que simplifica la cadena de suministro Maven offline y elimina la dependencia de un tercer partido no oficial (JitPack). **Alternativas consideradas:** (a) mantener FastOCR (rechazado: el usuario pidió Tika); (b) Tika core sin parser-ocr (no incluye capacidades OCR); (c) Tess4J directo (binario del sistema Tesseract + traineddata, fuera del enfoque delegado de Tika). **Build offline:** Tika Parser OCR 3.3.0 y sus transitivas deben estar en el repositorio Maven local; se resuelve una vez vía `mvn dependency:resolve` (requiere red) para que `mvn -o package` posterior sea offline. **Decisión (task 1.1, usuario):** resolver una vez en el repo Maven local vía Maven; restricción offline mantenida.

### D2 — Reescritura de `OcrTool` sobre Tika

`OcrTool` usa `org.apache.tika.parser.ocr.OcrTesseract` (o la API pública de Tika Parser OCR) para `image` y `pdf`, y `TikaDetector`/`Tika` para `available`. Cada acción crea el parser, lee el fichero, extrae el texto y aplica `max_chars`. Para `pdf`, Tika ya extrae texto de PDFs con capa de texto; para PDFs escaneados se recurre al parser OCR. El ciclo de vida del motor delegado se gestiona por llamada (abrir → extraer → cerrar) para evitar estado compartido en el bucle monohilo. Los fallos del motor delegado se capturan como `Throwable` y se convierten en `isError:true` claro sin matar el servidor (patrón actual de `OcrTool`, R-05).

### D3 — Impacto en el bucle monohilo y stdout/stderr

OCR por página puede ser lento (PDF multi-página); el bucle monohilo bloquea mientras se procesa (misma semántica que `shell`/`maven`, aceptado). `OcrTool` no escribe en `System.out`; solo `McpServer` emite JSON-RPC. Logs de Tika a stderr. `max_chars` y `page_from`/`page_to` acotan la salida y el tiempo de procesamiento.

## Risks / Trade-offs

- [Tika Parser OCR requiere un motor OCR externo (Tesseract) instalado] → si no está instalado, `available` reporta no disponible y `image`/`pdf` devuelven `isError`; especificado en la spec `ocr` «Portabilidad». Pruebas de error paths sin motor (siempre verdes).
- [Build offline: Tika Parser OCR y sus transitivas deben estar en el repo Maven local] → D1: resolver una vez para que `mvn -o package` sea offline; verificar con `mvn -o package`.
- [Tamaño del fat JAR crece con las transitivas de Tika] → crecimiento moderado; verificar peso en el build.
- [OCR no determinista y dependiente del motor delegado] → asserts tolerantes en tests (substring), OCR positivo guardado por disponibilidad del motor; verificación real queda en smoke manual (`[APROBACIÓN]`).
- [Idioma por defecto: `eng` (Tika/Tesseract) vs `spa`] → se decide en implementación según disponibilidad del paquete de idioma; la spec deja `lang` opcional.

## Migration Plan

Sin datos ni estado que migrar. `mvn package` genera el nuevo `target/mcp-server.jar` con Tika Parser OCR y sin FastOCR; los clientes MCP no necesitan cambios (`tools/call`, misma semántica de errores). Rollback: restaurar el JAR anterior; la herramienta `ocr` sigue presente pero con FastOCR (requiere revertir `pom.xml` y `OcrTool.java`). Sin impacto en el protocolo ni en las herramientas ya presentes.

## Open Questions

1. ¿Qué paquete de idioma de Tesseract instalar para validación real (`eng` por defecto vs `spa`)? Decidir en smoke; la spec deja `lang` opcional.
2. ¿La clase exacta de Tika Parser OCR a usar (`OcrTesseract` vs otra API pública) se confirma en implementación contra la versión 3.3.0 resuelta del repo local.
