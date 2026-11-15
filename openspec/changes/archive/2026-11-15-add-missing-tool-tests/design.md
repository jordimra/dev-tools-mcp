# Design — add-missing-tool-tests

## Decisiones

- **D1 — Tests de caracterización, no de corrección.** Los tests afirman el
  comportamiento observado de la línea base (quirks Q-01…Q-05 incluidos:
  búsquedas case-insensitive sensibles a acentos, tablas literales en
  `to_text`, anclas sin acentos, REAL `"20.0"`). Si un test fallara porque el
  comportamiento real difiere del supuesto, el test se ajusta al observado y
  la discrepancia se documenta (precedente: cambios fix-com-*).

- **D2 — Fixtures sintéticos en `@TempDir`** (convención del proyecto,
  DEC-6): SQLite (fichero `.db` temporal creado con sqlite-jdbc), Excel/Word
  (POI), PDF (PDFBox), Markdown (ficheros `.md` escritos por el test), shell
  (solo comandos inertes en scratch). Sin red, sin datos reales, sin
  dependencias de reloj/aleatoriedad.

- **D3 — ShellTool solo en scratch y con comandos inertes** (convención del
  inventario S del diagnóstico): `cmd /c echo`, `powershell -Command "Write-Output"`,
  `run` de binarios del sistema inofensivos; timeout verificado con comando
  que duerme (`ping -n 5 127.0.0.1` con `timeout: 2`) → `isError` por timeout.

- **D4 — `.doc` fuera de automatización** (DEC-6): en `WordToolTest` solo se
  cubren los rechazos documentados (create/replace/append sobre `.doc` →
  error "no soportado") y las acciones de `.docx`; `extract_text`/`info` de
  `.doc` real queda como verificación manual (W-09).

- **D5 — Sin dependencias nuevas**: JUnit 5 (DEC-5) + POI/PDFBox/sqlite-jdbc
  ya presentes en `pom.xml`.

## Impacto

- Bucle monohilo: sin impacto (solo `src/test`).
- stdout/stderr: sin impacto.
- Riesgo: bajo; la suite existente (445 `@Test`) debe seguir verde.
