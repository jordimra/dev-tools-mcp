# Design

## Context

~19 herramientas de `com.example.mcp.tools` redefinen helpers privados de
extracción de argumentos con la misma semántica (ver proposal.md — Por qué).
Contratos a respetar:
- `ToolAdapter`: los argumentos llegan como `Map` (o null); los enteros se
  leen vía `Number`, indiferente al tipo concreto (Integer/Long).
- El mensaje de error por argumento ausente es **comportamiento observable**
  congelado por tests de caracterización, con dos wordings coexistentes:
  «Falta el argumento '…'» (17 tools; línea base P-08) y «Falta el parámetro
  '…'» (`ExcelTool`, `WordTool`, `PdfTool`, `SqliteTool`, `ShellTool`; p. ej.
  `PdfToolTest.java:104`, `SqliteToolTest.java:184`, `ShellToolTest.java:147`).
- Suite de 552 tests como red de regresión; build offline (sin dependencias
  nuevas, DEC-5); bucle monohilo y stdout exclusivo del protocolo (el helper
  no hace I/O ni logs).

## Goals / Non-Goals

**Goals:**
- Un único punto de mantenimiento de la extracción/validación de argumentos.
- Invariante total del comportamiento observable (mensajes, excepciones,
  defaults).

**Non-Goals:**
- No unificar el wording de errores (comportamiento observable; requeriría
  cambio de spec).
- No modificar la lógica de negocio, acciones, salidas ni límites de las
  herramientas.

## Decisions

### D1 — Superficie de `ToolArgs` (clase final, métodos estáticos, sin dependencias)
- `String requiredStr(Map<String,Object> args, String key)` → lanza
  `IllegalArgumentException("Falta el argumento 'key'")`.
- `String requiredParam(Map<String,Object> args, String key)` → idem con
  wording «Falta el parámetro 'key'».
- `String optStr(Map<String,Object> args, String key)` → valor o null.
- `int intVal(Map<String,Object> args, String key, int def)` → `Number`
  (Integer/Long) → `intValue()`; ausente/null → `def`.
- `boolean boolVal(Map<String,Object> args, String key)` → `Boolean` → valor;
  ausente → false (semántica actual de `GitTool.boolArg`).
- El método concreto se ajusta a la semántica observada de cada helper
  particular **antes** de refactorizar ese tool (lectura previa obligatoria por
  tool; ver D3). Alternativas rechazadas: (a) interfaz `Args` + instancia por
  tool — más ruido sin beneficio (los tools son stateless); (b) librería
  externa de binding — viola el build offline y añade una capa.

### D2 — Wording conservado por herramienta
El refactor usa `requiredStr` o `requiredParam` según el wording actual de
cada tool. Los mensajes especiales locales (p. ej. `CsvTool` «(array de
filas)», `EchoTool` inline) se mantienen locales; no se fuerzan al helper.

### D3 — Refactor por tandas con suite verde
Tandas de 5-7 tools; antes de cada tool se leen sus helpers privados y se
documenta (en la tarea) cualquier semántica peculiar; tras cada tanda,
`mvn -o test` completo debe ser verde (guía `operations.apply` del config).
Orden sugerido: primero los tools con el helper canónico (DateTime, Encoding,
Hash, Template…), luego los con variantes (Csv, Git, Browser, Ocr) y por
último los de wording «parámetro» (Excel, Word, Pdf, Sqlite, Shell).

## Risks / Trade-offs

- [Diferencias sutiles entre helpers (defaults, manejo de null, tipos)] →
  lectura previa por tool (D3) + suite completa verde tras cada tanda.
- [Un test asera un wording y el refactor lo altera por error] → los tests
  existentes (`PdfToolTest`, `SqliteToolTest`, `ShellToolTest`, `EchoToolTest`
  vía protocolo P-08) son la puerta de salida; no se editan en este cambio.
- [`ToolArgsTest` insuficiente para cubrir todos los defaults] → la cobertura
  real la aporta la suite existente por herramienta; `ToolArgsTest` cubre la
  API nueva en aislamiento.

## Migration Plan

Sin migración de datos ni de API. Rollback: `git revert` por tanda. Sin efecto
sobre el fat JAR ejecutable más allá del código refactorizado (mismo
comportamiento).
