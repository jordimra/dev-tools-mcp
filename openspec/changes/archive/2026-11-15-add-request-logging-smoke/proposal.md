# Propuesta: Registro de peticiones y script de smoke

## Por qué

Dos mejoras de observabilidad/automatización (revisión de mejoras 2026-11-15,
M09):

1. **Sin registro de peticiones.** Hoy solo se loguean los errores de
   herramienta (`ToolAdapter.java:43`, `logger.error`). No hay forma de saber
   por stderr qué herramienta se invocó, cuánto tardó y si falló, sin añadir
   depuración. Para un servidor long-running detrás de un LLM, una línea por
   petición en stderr es el mínimo razonable de observabilidad (hipótesis de
   valor, señalada como no verificada).
2. **Smoke no reproducible.** El comando de humo está documentado en
   `openspec/config.yaml` (`Get-Content req.jsonl | java -jar
   target\mcp-server.jar`) pero es manual y ad-hoc: no existe ningún script
   que construya la petición, ejecute el fat JAR y verifique la salida
   (31 herramientas, `echo`, `ping`, cierre limpio con código 0).

## Qué

- **Log por petición (stderr):** el adaptador registra una línea por
  `tools/call` con nombre de herramienta, duración (ms) y resultado
  (ok / error), vía SLF4J (ya puenteado a stderr por log4j2; nada a stdout).
  El identificador JSON-RPC no figura porque el handler del SDK no expone el
  `id` de transporte en `CallToolRequest` (acotación explícita, D1).
- **`scripts/smoke.ps1`:** script idempotente (PowerShell 5.1+) que:
  comprueba que `target/mcp-server.jar` existe (si no, indica `mvn -o
  package`), genera un `req.jsonl` temporal (initialize,
  notifications/initialized, tools/list, echo, ping), ejecuta el fat JAR,
  verifica las salidas esperadas y el código de salida 0, e imprime
  PASS/FAIL por comprobación. Sin red, sin dependencias.
- Delta de spec: `seguridad-y-limites` ADDED «Registro de peticiones».

## Evidencia

- `src/main/java/com/example/mcp/ToolAdapter.java:41-44` (solo `logger.error`).
- `openspec/config.yaml` (comando smoke documentado, no automatizado).
- Revisión de mejoras 2026-11-15, M09.
- Spec `seguridad-y-limites` «Canal stdout exclusivo» (los logs van a stderr).

## Fuera de alcance

- No se añaden métricas, tracing ni niveles configurables de log.
- No se cambia la semántica de las herramientas ni el protocolo.
- `smoke.ps1` no compila ni instala nada (asume JAR construido).
