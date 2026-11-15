# Propuesta: Higiene y documentación del repositorio

## Por qué

Cuatro problemas de higiene detectados (revisión de mejoras 2026-11-15, M08):

1. **Sin README.** La raíz no tiene `README.md` pese a 31 herramientas, 32
   specs y un fat JAR; la construcción/smoke solo están documentadas en
   `openspec/config.yaml` (contexto de agentes, no de humanos).
2. **Comentario obsoleto.** `Main.java:91` documenta `ocr` como «FastOCR,
   Windows-only» tras el cambio `cambio-implementacion-ocr-tika-parser`
   (motor actual: Tika Parser OCR delegando en Tesseract, portable
   win/linux/mac según `OcrTool.checkOs`).
3. **`.gitignore` ajeno al proyecto.** Pertenece a otra extensión VS Code
   (entradas `build/package-vsix.ps1`, `extension/out/`, `sandbox/`,
   `dev-dist/`, `.vscode-test/`, `*.prefactpro.json`…), ya señalado en el
   diagnóstico inicial §7.1 (2026-11-05) y sin corregir.
4. **Residuo `package.json`/`package-lock.json`/`node_modules/uv` (R-11,
   DEC-7 pendiente).** El paquete npm `uv` 1.4.0 está marcado como
   *deprecated* en el registry («Use NodeBuffer.isUtf8() instead»);
   `package.json` no declara scripts y ni `pom.xml` ni `src/` lo refieren
   (verificado por grep: solo citas históricas en `docs/openspec/`). Es
   residuo. DEC-7 lo dejó pendiente de confirmación; la decisión de
   eliminación se toma en este cambio por delegación previa del usuario
   (instrucción de la sesión de revisión 2026-11-15).

## Qué

- `README.md` en la raíz (español): qué es, tabla de herramientas,
  arquitectura (Main → McpServerFactory → StdioProtocolGuard → SDK mcp-core
  2.1.0 → ToolAdapter → Tool), requisitos, build (`mvn -o package` →
  `target/mcp-server.jar`), tests (`mvn -o test`), smoke (`scripts/smoke.ps1`
  y comando manual), registro en cliente MCP, restricciones de diseño
  (stdout exclusivo del protocolo, logs en stderr, build offline,
  Windows-first, alcance local sin sandbox DEC-4) y apunte a
  `docs/openspec/`.
- `.gitignore` propio: conserva las ignoras necesarias (`target/`,
  `driver/`, `node_modules/`, `.agents/`, `.vscode/`, logs, temporales de
  editor) y descarta las entradas de la otra extensión.
- Corrección del comentario de `Main.java:91`.
- Eliminación de `package.json`, `package-lock.json` y `node_modules/`
  [APROBACIÓN — decisión delegada; tarea 4.1].

## Evidencia

- Raíz del repo (ausencia de README); `Main.java:91`; `.gitignore` (entradas
  de VS Code/CMake/PWA); `package-lock.json` (uv 1.4.0 deprecated).
- Diagnóstico §7.1 (contradicciones), §7 DEC-7, §4 R-11.
- `grep` 2026-11-15: sin referencias a `uv`/npm fuera de `docs/openspec/`.

## Fuera de alcance

- No se modifica `docs/openspec/` (línea base histórica: R-11/DEC-7 quedan
  documentados allí como estaban).
- No se cambia ninguna herramienta, spec ni dependencia de `pom.xml`.
