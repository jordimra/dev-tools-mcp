# Design — fix-w3cclient-objectmapper-reuse

## Decisiones

- **D1 — `parseQuietly` como método de instancia** que usa el campo `json`
  (ya existente, línea 44). `ObjectMapper` es thread-safe tras la
  configuración, y en este servidor el cliente W3C se usa desde el bucle
  monohilo de herramientas (lock de `ToolAdapter`), sin riesgo de carrera.
  Alternativa descartada: mapper `static final` compartido — más acoplamiento
  innecesario cuando la instancia ya tiene uno.

- **D2 — Semántica conservada exactamente:** body nulo/vacío → `null`;
  excepción de parseo → `null` (los llamadores `check`/`parse` ya la tratan).

## Impacto

- Bucle monohilo: sin cambio de semántica; menos asignaciones por round-trip.
- stdout/stderr: sin cambios.
- Riesgo: mínimo; regresión vía `W3cClientTest` (driver falso) +
  `BrowserToolTest`.
