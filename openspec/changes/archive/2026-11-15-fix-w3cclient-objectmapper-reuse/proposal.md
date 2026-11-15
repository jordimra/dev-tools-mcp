# Propuesta: Reutilizar el ObjectMapper en W3cClient

## Por qué

`W3cClient.parseQuietly` instancia un `new ObjectMapper()` en cada respuesta
del driver (`W3cClient.java:299`), aunque la clase ya dispone de un
`ObjectMapper` de instancia (campo `json`, línea 44, usado para serializar).
Cada round-trip W3C (url, title, find, click…) construye así un mapper de
peso evitable. Oportunidad de calidad/rendimiento señalada en la revisión de
mejoras 2026-11-15 (M07); hipótesis de impacto marginal, no medida.

## Qué

`parseQuietly` reutiliza el mapper de la instancia (se convierte en método de
instancia). Comportamiento invariante: mismo parseo tolerante (JSON no válido
→ `null`, como hoy). Sin cambios de spec (`skip_specs`).

## Evidencia

- `src/main/java/com/example/mcp/browser/W3cClient.java:297-303` (creación por
  respuesta) y `:44` (campo `json` existente).
- Revisión de mejoras 2026-11-15, M07.

## Fuera de alcance

- No se cambia el protocolo W3C implementado, los timeouts ni los mensajes de
  error.
- No se introduce dependencia nueva.
