# Design

## Context

`openspec/config.yaml` es la restricción obligatoria de todos los artefactos
OpenSpec (se inyecta como contexto en cada `openspec instructions`). Sus
secciones `context` y `rules.design` describen la arquitectura pre-SDK
(`McpServer.java`, "JSON-RPC a mano") y una orden de resolución de D-01/D-02 ya
cumplida (ver proposal.md — Por qué). Ver propuesta para la motivación.

## Goals / Non-Goals

**Goals:**
- Contexto y reglas coherentes con la arquitectura actual para los futuros
  cambios.
- D-01/D-02 documentados como resueltos con referencia al cambio y al test de
  regresión (registro histórico, no borrado).

**Non-Goals:**
- No reescribir `config.yaml` completo; no tocar `rules.proposal`,
  `rules.specs`, `rules.tasks` ni `operations`.

## Decisions

### D1 — Edición mínima de `context`
Sustituir únicamente:
1. La línea de arquitectura ("JSON-RPC 2.0 línea a línea implementado a mano
   (JsonUtil, sin framework)") por: el protocolo lo gestiona el SDK oficial
   (`mcp-core` 2.1.0) montado sobre el pre-filtro `StdioProtocolGuard`
   (conserva las semánticas de línea base); `JsonUtil` solo lo usan el
   pre-filtro y los tests.
2. El bloque "Defectos conocidos que DEBEN resolverse en el primer cambio" por
   una nota: D-01 y D-02 **resueltos** — D-01 por el cambio #1 con regresión
   P-09/P-10 (`McpServerProtocolTest`), D-02 con regresión F-06
   (`FileToolFindFilesTest`); no volver a abordarlos.
Alternativas: (a) reescritura completa del `context` — rechazada (riesgo de
alterar reglas validadas por 20 cambios archivados); (b) borrar el bloque de
defectos — rechazada (la referencia al fix y al test tiene valor de registro).

### D2 — Actualización de `rules.design`
La línea "respetar la arquitectura existente (Main → McpServer → Tool +
JsonUtil)" pasa a "(Main → McpServerFactory → StdioProtocolGuard → SDK
mcp-core 2.1.0 → ToolAdapter → Tool)". Resto de la regla intacto.

## Risks / Trade-offs

- [Edición YAML que rompa la sintaxis] → verificar tras editar con
  `openspec list --json` y `openspec context --json` (deben responder con la
  raíz y sin error).
- [Pérdida de matices al condensar D-01/D-02] → conservar los IDs y las
  referencias a tests; el detalle histórico completo queda en
  `docs/openspec/diagnostico-inicial.md` (línea base inmutable).

## Migration Plan

Sin migración (solo documentación). Rollback: `git revert` del commit del
cambio.
