# Propuesta: Sincronizar la spec `protocolo-mcp` con la herramienta `browser`

## Por qué

El requirement «Enumeración de herramientas» de la spec principal `protocolo-mcp`
declara que `tools/list` expone «las 30 herramientas registradas» y enumera una
lista sin `browser` (spec.md:24,28,107); los escenarios «tools/list tras el
handshake» y «tools/list tras el handshake completo» afirman igualmente 30.

La implementación expone 31 herramientas: `Main.tools()` registra `BrowserTool`
(cambio `add-browser-control`, archivado 2026-11-13) y el test de caracterización
ya lo refleja (`McpServerProtocolTest.java:188` afirma 31). La propuesta de
`add-browser-control` declaró el impacto en la línea base P-02 («`tools/list`
devuelve una herramienta más; se actualiza el test de caracterización») y
actualizó únicamente el test; la spec principal quedó desactualizada.

Es la única deriva detectada entre spec, test e implementación (revisión de
mejoras 2026-11-15, M01). Corregirla restaura la trazabilidad
spec⇄implementación⇄test exigida por el flujo OpenSpec del proyecto.

## Qué

- Requirement MODIFIED en `protocolo-mcp` («Enumeración de herramientas»):
  31 herramientas, lista que incluye `browser`, con la fuente citada
  (línea base P-02 + ampliaciones `add-tool-suite`, `add-ocr-tool`,
  `add-com-analysis-tools` y `add-browser-control`).
- Los dos escenarios que afirman el recuento (requisitos «Enumeración de
  herramientas» y «Gateo de operaciones tras el handshake») se actualizan a 31.
- Sin cambios de código ni de semántica: `McpServerProtocolTest` ya verifica
  el comportamiento (31 herramientas).

## Evidencia

- `openspec/specs/protocolo-mcp/spec.md:24,28,107` (30 herramientas, sin `browser`).
- `src/main/java/com/example/mcp/Main.java` (`tools()`: 31 instancias, incluye `BrowserTool`).
- `src/test/java/com/example/mcp/McpServerProtocolTest.java:188` (afirma 31).
- `openspec/changes/archive/2026-11-13-add-browser-control/proposal.md:33-35`
  (impacto P-02 declarado; solo se actualizó el test).

## Fuera de alcance

- No se modifica la semántica de protocolo ni el comportamiento del servidor.
- No se añaden ni eliminan herramientas.
- No se tocan otras specs ni el código fuente.
