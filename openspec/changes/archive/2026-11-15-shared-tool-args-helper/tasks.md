# Tasks

## 1. Utilidad compartida `ToolArgs`

- [x] 1.1 Crear `src/main/java/com/example/mcp/ToolArgs.java` (clase final, métodos estáticos, sin dependencias nuevas, Javadoc en español): `requiredStr` (mensaje «Falta el argumento '<key>'»), `requiredParam` (mensaje «Falta el parámetro '<key>'»), `optStr` (valor o null), `intVal` (Number Integer/Long → `intValue()`; ausente/null → default), `boolVal` (Boolean → valor; ausente → false). Verificación: `mvn -o compile` exit 0.
- [x] 1.2 Crear `src/test/java/com/example/mcp/ToolArgsTest.java` (JUnit 5, sin red): wordings exactos de `requiredStr`/`requiredParam` ante ausencia, `optStr` presente/ausente, `intVal` con Integer, Long, default por ausencia y null, `boolVal` con true/false/ausente. Verificación: `mvn -o test -Dtest=ToolArgsTest` verde.

## 2. Refactor: tools con wording «argumento»

- [x] 2.1 Refactorizar a `ToolArgs` los helpers privados de: `DateTimeTool`, `EncodingTool`, `HashTool`, `TemplateTool`, `ZipTool`, `PropertiesTool`. Leer antes cada helper y conservar wording, defaults y excepción exactos; sin tocar lógica de negocio. Verificación: `mvn -o test` completo verde tras el grupo.
- [x] 2.2 Refactorizar a `ToolArgs` los helpers privados de: `JsonTool`, `DiffTool`, `XmlTool`, `RegistryTool`, `ProcessTool`, `ServiceTool`, `GitTool` (conservar la semántica particular de `subArg`/`boolArg`/`opt`; mantener local lo que no encaje en la API de `ToolArgs`). Verificación: `mvn -o test` completo verde tras el grupo.
- [x] 2.3 Refactorizar a `ToolArgs` los helpers privados de: `MavenTool`, `ClipboardTool`, `BrowserTool` (solo `req`/`opt`/`intArg`; `boolArg` con default se conserva local, design D3), `CsvTool` (`req`/`intArg`/`optList`; `reqMatrix` con mensaje «(array de filas)» se conserva local) y `EchoTool` (mensaje inline P-08 vía `ToolArgs.requiredStr`). `OcrTool` se conserva íntegro local: su `num` tolera args null y parsea strings a entero, y `required` tolera args null — semántica no canónica que cambiaría el comportamiento observable (design D3). Verificación: `mvn -o test` completo verde tras el grupo.

## 3. Refactor: tools con wording «parámetro»

- [x] 3.1 Refactorizar a `ToolArgs.requiredParam` los helpers `req`/`required` de: `ExcelTool`, `WordTool`, `PdfTool`, `SqliteTool`, `ShellTool` (wording «Falta el parámetro '…'» congelado por caracterización). Sus helpers `num` (CCE en no-Number) y `bool` (parseBoolean + default) se conservan locales por semántica no canónica (design D3). Verificación: `mvn -o test` completo verde, incluidos los asserts de wording de `PdfToolTest`, `SqliteToolTest` y `ShellToolTest`.

## 4. Verificación final

- [x] 4.1 Verificación integral: `mvn -o test` verde (suite completa) y `mvn -o package` genera `target/mcp-server.jar` y `powershell -NoProfile -File scripts/smoke.ps1` termina en PASS. Verificación: exit code 0 en los tres comandos.

## Workflow follow-up

- Archivar el cambio tras la revisión (sin deltas de spec por `skip_specs: true`).
