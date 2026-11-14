# Design — fix-protocolo-mcp-tools-list

## Decisiones

- **D1 — Solo documentación, cero código.** El comportamiento observable ya es
  el de 31 herramientas (verificado por `McpServerProtocolTest:188` y por
  `Main.tools()`); el delta corrige la spec principal, no la implementación.
  Al archivarse, el sync de deltas actualizará
  `openspec/specs/protocolo-mcp/spec.md` (los dos requirements MODIFIED se
  sustituyen por el texto del delta).

- **D2 — Formato del delta.** Dos requirements MODIFIED (reescritos íntegros
  con sus escenarios), sin ADDED/REMOVED: «Enumeración de herramientas» y
  «Gateo de operaciones tras el handshake» (contiene el segundo escenario que
  afirma el recuento de 30).

## Impacto

- Bucle monohilo: ninguno.
- stdout/stderr: ninguno.
- Dependencias: ninguna (build offline inalterado).
- Riesgo: mínimo; la verificación es el test existente (31 herramientas) y el
  estado verde de la suite.
