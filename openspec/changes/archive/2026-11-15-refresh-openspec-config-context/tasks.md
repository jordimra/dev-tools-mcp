# Tasks

## 1. Sincronización de `openspec/config.yaml`

- [x] 1.1 Actualizar la sección `context`: sustituir la línea de arquitectura ("JSON-RPC 2.0 línea a línea implementado a mano (JsonUtil, sin framework)") por la actual (protocolo delegado al SDK oficial `mcp-core` 2.1.0 montado sobre el pre-filtro `StdioProtocolGuard`; `JsonUtil` solo lo usan el pre-filtro y los tests) y sustituir el bloque «Defectos conocidos que DEBEN resolverse en el primer cambio» por una nota de que D-01 y D-02 están resueltos, con referencia al cambio que corrigió cada uno y a su test de regresión (D-01: P-09/P-10 en `McpServerProtocolTest`; D-02: F-06 en `FileToolFindFilesTest`). Verificación: `openspec context --json` responde sin error y `grep` del fichero muestra "mcp-core" en `context` y "resueltos" en el bloque de defectos.
- [x] 1.2 Actualizar `rules.design`: sustituir "(Main → McpServer → Tool + JsonUtil)" por "(Main → McpServerFactory → StdioProtocolGuard → SDK mcp-core 2.1.0 → ToolAdapter → Tool)"; resto de la regla intacto. Verificación: `git diff openspec/config.yaml` muestra solo los dos bloques editados (context + esa línea) y `openspec list --json` responde sin error.

## 2. Verificación final

- [x] 2.1 Comprobar integridad del flujo OpenSpec y de la línea base (cambio de documentación pura): ejecutar `openspec list --json` (raíz OK, sin cambios activos alterados) y `mvn -o test` (suite completa verde). Verificación: exit code 0 en ambos.

## Workflow follow-up

- Archivar el cambio tras la revisión (no toca `openspec/specs/`, por lo que el archive solo mueve la carpeta al historial).
