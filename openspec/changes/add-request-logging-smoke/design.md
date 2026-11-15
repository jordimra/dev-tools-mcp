# Design — add-request-logging-smoke

## Decisiones

- **D1 — Log en `ToolAdapter` (SLF4J, stderr).** En el handler ya
  sincronizado del adaptador: medir `System.nanoTime()` antes/después de
  `tool.execute` y emitir `logger.info("[MCP] tools/call {} → {} en {} ms",
  tool.name(), ok|error, ms)` (o `logger.error` reutilizando el mensaje
  existente en fallo). El handler del SDK (`SyncToolSpecification`) no expone
  el `id` JSON-RPC en `CallToolRequest`, por lo que la línea **no incluye el
  id** (acotación explícita; si el SDK lo expusiera en una versión futura,
  sería una ampliación). SLF4J ya está puenteado a stderr (bridge log4j2,
  pom existente): sin dependencias nuevas, sin riesgo para stdout.

- **D2 — `scripts/smoke.ps1` (PowerShell 5.1+, Windows-first).**
  Comprobaciones: (1) existe `target/mcp-server.jar` (si no, error con
  indicación de `mvn -o package`); (2) genera `req.jsonl` en `$env:TEMP` con
  initialize + notifications/initialized + tools/list + echo + ping; (3)
  ejecuta `java -jar` con la entrada UTF-8 y captura stdout/stderr/exit code;
  (4) verifica: exit 0, stdout contiene las 5 respuestas JSON-RPC esperadas
  (protocolVersion, array `tools` de 31, texto de echo, `{}` de ping), stderr
  contiene «Servidor finalizado» y la línea de registro de `echo` (D1).
  Salida: `PASS/FAIL` por comprobación + resumen; exit code 0/1. Idempotente
  y sin red.

- **D3 — Regresión del log:** la verificación de la línea de registro se
  cubre con el smoke (D2.4); la suite JUnit debe seguir verde (el log no
  cambia comportamientos).

## Impacto

- Bucle monohilo: sin impacto (una línea de log por petición).
- stdout/stderr: stdout inalterado; stderr gana una línea por `tools/call`.
- Riesgo: bajo.
