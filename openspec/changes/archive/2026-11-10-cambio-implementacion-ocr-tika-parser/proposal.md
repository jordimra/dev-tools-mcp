# Proposal

## Why

El servidor ya expone la herramienta `ocr` sobre FastOCR (motor nativo Java/JVM, Windows-only), pero el usuario quiere cambiar la implementación del OCR a la librería **Apache Tika Parser OCR module 3.3.0** (parte del ecosistema Apache Tika). FastOCR es propietario de un tercero (JitPack), solo funciona en Windows 10/11 x86_64 y empaqueta una DLL nativa (JNI sobre `Windows.Media.Ocr`). Tika Parser OCR es de Apache (licencia Apache 2.0), multiparada y puede delegar en motores OCR externos (como Tesseract), lo que mejora la portabilidad y elimina la dependencia de un tercer partido no oficial. Además, Tika ya se usa indirectamente en el ecosistema Apache del proyecto (PDFBox, POI), lo que simplifica la cadena de suministro Maven offline.

## What Changes

- **Cambio de motor OCR:** reemplazar `com.github.andrestubbe:FastOCR:0.1.2` (JitPack) por `org.apache.tika:tika-parser-ocr:3.3.0` (Maven Central) como dependencia de runtime en `pom.xml`, eliminando el repositorio JitPack.
- **Reescritura de `OcrTool`:** reimplementar las acciones `image`, `pdf` y `available` sobre Tika Parser OCR en lugar de FastOCR, manteniendo el mismo contrato `Tool` (dispatch por `action`, `inputSchema` con `action`/`path`/`lang`/`page_from`/`page_to`/`max_chars`, salida acotada a `max_chars`, errores como `isError:true`, solo lectura).
- **Espec `ocr` actualizada:** delta spec sobre `openspec/specs/ocr/spec.md` para reflejar el nuevo motor y su comportamiento (disponibilidad, idiomas, portabilidad, límites).
- **Espec `seguridad-y-limites` actualizada:** el límite de salida de `ocr` (100 000 caracteres) se mantiene; no hay cambio de requirement salvo que el nuevo motor lo exija.
- **Espec `protocolo-mcp` sin cambios:** la herramienta `ocr` sigue registrada entre las 30 herramientas; no cambia el nombre ni la superficie de protocolo.
- **Tests:** tests de regresión JUnit 5 para validación de entradas, truncado `max_chars`, `available`, y caminos de error (motor no disponible, SO no soportado) sin depender del motor OCR real.

## Capabilities

### New Capabilities

- (ninguna: la capacidad `ocr` ya existe; este cambio modifica su implementación interna)

### Modified Capabilities

- `ocr`: el motor OCR subyacente cambia de FastOCR a Apache Tika Parser OCR 3.3.0. Los requisitos de comportamiento (texto reconocido, `max_chars`, `isError`, `available`, solo lectura, portabilidad) se mantienen; cambia la forma de alcanzarlos (nueva dependencia, nueva API del motor). Crea `specs/ocr/spec.md` como delta spec.

## Impact

- **Nuevo/Modificado:** `OcrTool.java` (reescritura sobre Tika), `pom.xml` (sustitución de dependencia FastOCR → Tika Parser OCR 3.3.0, eliminación del repositorio JitPack), `specs/ocr/spec.md` (delta).
- **Dependencia de runtime:** `org.apache.tika:tika-parser-ocr:3.3.0` trae dependencias transitivas de Tika (core, parser, mime, etc.); deben estar disponibles en el repositorio Maven local para cumplir el build offline (`mvn -o package`). Justificación explícita requerida en design (config: "No añadir dependencias de RUNTIME nuevas sin justificación explícita en design").
- **Canal de protocolo:** sin cambios; stdout solo JSON-RPC, logs a stderr.
- **Fuera de alcance:**
  - Geometría por palabra (bounding boxes) ni confianza por token: solo texto reconocido.
  - OCR en Linux/macOS si Tika Parser OCR no tiene motor disponible allí: se mantiene Windows-first salvo que el cambio declare lo contrario.
  - Allow-lists, sandboxes ni restricciones de rutas (DEC-4 se conserva).
  - No toca quirks congelados ni los defectos D-01/D-02.

## Impact (words: ~220)
