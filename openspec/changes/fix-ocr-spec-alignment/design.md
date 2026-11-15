# Design — fix-ocr-spec-alignment

## Decisiones

- **D1 — Reutilizar `ExternalProcess` para invocar `tesseract`.** Sustituye el
  `ProcessBuilder` a mano de `OcrTool.ocrReadImage`/`isOcrEngineAvailable`/
  `getSupportedLanguages` por `ExternalProcess.run(argv, timeoutMs, null)`
  (timeout con `destroyForcibly`, UTF-8, exit code, resolución `.exe` en
  Windows). Consistente con el resto de herramientas (git/maven/registry/…).
  Semántica conservada: fallo del motor → `isError` claro (design D3 anterior
  de `add-ocr-tool`), sin matar el servidor (R-05).

- **D2 — Timeout de 120 s por invocación (`OCR_TIMEOUT_S`).** Constante
  `static final` package-private (visible a tests). El límite por página en
  PDF (N × 120 s en el peor caso) es coherente con los topes existentes de
  otras herramientas (`shell` 300 s). Al excederlo: `isError:true` con
  «Timeout de OCR (120 s)».

- **D3 — Seama de test (`ocrRunner`).** Campo `static volatile OcrRunner ocrRunner`
  (package-private) para que los tests verifiquen idioma/timeout/limpieza sin
  requerir Tesseract instalado (convención: tests sin binarios externos,
  sin red). Desviación aplicada respecto al diseño original
  (`Function<List<String>, ExternalProcess.Result>`): se declara la interfaz
  local `OcrRunner { Result run(List<String> argv, long timeoutMs) throws
  IOException; }` porque `ExternalProcess.run` lanza `IOException` (incompatible
  con `Function`) y el timeout es por llamada (120 s en el OCR, 10 s en el
  sondeo de `--version`/`--list-langs`). Defecto: `(argv, ms) ->
  ExternalProcess.run(argv, ms, null)`.

- **D4 — Parsing de `--list-langs`.** `tesseract --list-langs` imprime una
  línea de cabecera («List of available languages…:») seguida de los códigos
  (uno por línea). Se extraen los tokens de las líneas sin dos puntos; lista
  vacía → «(ninguno reportado)». Timeout del sondeo: 10 s.

- **D5 — Limpieza del temporal.** El PNG de página se elimina en `finally`
  (`Files.deleteIfExists`) tras finalizar el proceso; `deleteOnExit` se
  conserva como respaldo.

## Impacto

- Bucle monohilo: la operación pasa de **sin límite** a ≤ 120 s por invocación.
- stdout/stderr: sin cambios (los errores salen como resultado `isError`).
- Dependencias: ninguna nueva (build offline inalterado).
- Riesgo: medio-bajo; la rama sin Tesseract (mayoría de entornos) se verifica
  en tests existentes; los cambios con motor se cubren vía `ocrRunner`.
