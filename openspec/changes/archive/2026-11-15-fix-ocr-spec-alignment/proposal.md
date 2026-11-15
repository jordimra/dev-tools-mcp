# Propuesta: Alinear `ocr` con su spec y blindar su ejecución

## Por qué

Tres desviaciones detectadas en la revisión de mejoras 2026-11-15 (M03+M04):

1. **Idiomas no implementados (M03).** La spec `ocr` «Disponibilidad del
   motor» exige que `available` «liste los paquetes de idioma instalados»,
   pero la implementación devuelve siempre `["eng"]`
   (`OcrTool.getSupportedLanguages()`, línea 333-337, con comentario
   explícito de que no se consulta el motor).
2. **Ejecución sin límite temporal (M04).** `ocrReadImage()` ejecuta
   `tesseract` con `proc.waitFor()` sin timeout (`OcrTool.java:294`). En el
   bucle monohilo del servidor, un hang del motor bloquea indefinidamente
   todas las peticiones (amplifica R-06); es la única operación del servidor
   sin límite temporal (todas las demás herramientas tienen tope, spec
   `seguridad-y-limites`).
3. **Temporales no limpiados (M04).** Cada página de PDF renderizada escribe
   un PNG temporal con `deleteOnExit` (`OcrTool.java:278-282`): en un PDF de
   N páginas se acumulan N ficheros en `%TEMP%` hasta salir el JVM.

## Qué

- **Idiomas:** `available` consulta `tesseract --list-langs` (vía
  `ExternalProcess`, timeout acotado) y lista los idiomas realmente
  instalados; si el motor no reporta lista, se indica explícitamente
  «(ninguno reportado)».
- **Timeout:** la ejecución de `tesseract` (OCR de imagen y de cada página de
  PDF) se limita a 120 s (constante `OCR_TIMEOUT_S`); al excederlo se mata el
  proceso y se responde `isError:true` con mensaje claro, sin interrumpir el
  servidor.
- **Temporales:** el PNG de cada página se elimina tras terminar `tesseract`
  (finally), sin depender de `deleteOnExit`.
- Delta de specs: `ocr` (MODIFIED «Disponibilidad del motor») y
  `seguridad-y-limites` (ADDED «Límite temporal del motor OCR»).

## Evidencia

- `openspec/specs/ocr/spec.md` (requirement «Disponibilidad del motor»).
- `src/main/java/com/example/mcp/tools/OcrTool.java:278-305` (temporales,
  waitFor sin timeout), `:333-337` (`getSupportedLanguages` fijo).
- Diagnóstico §4 R-06 (bucle monohilo); spec `seguridad-y-limites`
  (convención de límites por herramienta).

## Fuera de alcance

- No se cambia el motor (Tika Parser OCR + Tesseract), el DPI (300) ni el
  idioma por defecto (`eng`).
- No se añade parámetro de timeout configurable (constante; si se necesitará
  parametrizar, será un cambio futuro).
- No se tocan otras herramientas.
