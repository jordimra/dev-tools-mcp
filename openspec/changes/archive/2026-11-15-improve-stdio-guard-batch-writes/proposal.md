# Propuesta: Escrituras por lotes en `ResponseLineCounter` (StdioProtocolGuard)

## Por qué

El contador de líneas que mide las respuestas del SDK sobre stdout
(`StdioProtocolGuard.ResponseLineCounter`, `StdioProtocolGuard.java:419-449`)
delega `write(byte[], off, len)` en `write(int)` byte a byte: cada respuesta
del SDK (hasta 100 000 caracteres por los límites de `source`/`script`/
`disasm`) genera ~100 000 llamadas individuales, cada una con sincronización
sobre el `PrintStream` subyacente.

No es un defecto detectado (la corrección de comportamiento está verificada
por `StdioProtocolGuardTest` y `McpServerProtocolTest`): es una oportunidad de
rendimiento/código — hipótesis no medida de coste por respuesta grande,
señalada en la revisión de mejoras 2026-11-15 (M06).

## Qué

`write(byte[], off, len)` cuenta los `\n` del rango directamente y escribe el
buffer completo en una sola `super.write(b, off, len)` (conservando
`suppressCounting` para las escrituras directas del guard). `write(int)` se
mantiene sin cambios (los escritores pueden seguir usándolo).

Comportamiento invariante: misma semántica de conteo (un `\n` bruto por
respuesta del SDK), mismo monitor `out`, mismo hold de EOF. Por eso el cambio
declara `skip_specs`: ninguna spec se modifica.

## Evidencia

- `src/main/java/com/example/mcp/StdioProtocolGuard.java:439-444` (delegación
  byte a byte).
- Revisión de mejoras 2026-11-15, M06 (hipótesis de rendimiento, no medida).
- Tests de referencia: `StdioProtocolGuardTest` (conteo y hold de EOF),
  `McpServerProtocolTest` (sesión completa).

## Fuera de alcance

- No se cambia la arquitectura del guard ni la semántica de protocolo.
- No se sustituye `PrintStream` ni el transporte del SDK.
