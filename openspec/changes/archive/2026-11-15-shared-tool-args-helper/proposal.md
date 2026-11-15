# Propuesta: Utilidad compartida de argumentos de herramientas (`ToolArgs`)

## Por qué

~19 herramientas de `com.example.mcp.tools` redefinen en privado helpers de
extracción de argumentos idénticos (`req`/`required`, `intArg`/`num`,
`boolArg`, `opt`): null-check con `IllegalArgumentException("Falta el …
'key'")`, conversión `Number`→int y valor por defecto. La duplicación (~150-200
líneas) obliga a tocar 19 ficheros para cualquier ajuste del contrato de
argumentos y ya ha producido **inconsistencia de wording observable**: 17 tools
usando «Falta el argumento '…'» (línea base P-08: `echo` sin `message` →
`isError` "Falta el argumento 'message'") frente a `ExcelTool.java:779`,
`WordTool.java:716`, `PdfTool`, `SqliteTool` y `ShellTool` con «Falta el
parámetro '…'» (wording congelado por tests de caracterización:
`PdfToolTest.java:104`, `SqliteToolTest.java:184`, `ShellToolTest.java:147`).

## Qué cambios

- Nueva clase `com.example.mcp.ToolArgs` (sin dependencias nuevas): métodos
  estáticos de extracción tipada — string requerido con **wording configurable**
  («argumento»/«parámetro»), string opcional, entero vía `Number` (Integer/Long,
  contrato documentado en `ToolAdapter`), booleano y lista de strings, con
  valores por defecto.
- Refactor de las ~19 herramientas a la utilidad compartida, **conservando el
  wording y los defaults exactos de cada tool** (sin unificar mensajes: el
  wording es comportamiento observable congelado por tests).
- Nuevo test unitario `ToolArgsTest` (extracción, defaults, wordings,
  `Number`→int con Integer y Long, errores).
- Sin cambio de comportamiento: mismos mensajes, misma excepción
  (`IllegalArgumentException` → `isError` vía `ToolAdapter`); la suite de 552
  tests actúa de regresión.

## Capacidades

### Nuevas capacidades

(ninguna)

### Capacidades modificadas

(ninguna — refactor de pureza: invariante el comportamiento observable,
incluido el wording de errores (P-08 y tests de caracterización); el cambio
declara `skip_specs: true`, precedente `improve-stdio-guard-batch-writes`)

## Impacto

- `src/main/java/com/example/mcp/ToolArgs.java` (nuevo).
- ~19 herramientas en `com.example.mcp.tools` (solo helpers privados; la lógica
  de negocio de cada acción queda intacta).
- `src/test/java/com/example/mcp/ToolArgsTest.java` (nuevo).
- Sin dependencias nuevas (build offline, DEC-5); sin efecto en el bucle
  monohilo ni en stdout/stderr.

## Fuera de alcance

- No se unifica el wording de los mensajes de error (comportamiento observable;
  una unificación requeriría cambios de spec y de tests congelados).
- No se modifica la interfaz `Tool`, `ToolAdapter`, `StdioProtocolGuard` ni el
  protocolo.
- No se cambian acciones, salidas, límites ni lógica de negocio de ninguna
  herramienta.
- No se tocan quirks congelados (DEC-3).
