# Design — improve-stdio-guard-batch-writes

## Decisiones

- **D1 — Conteo por lote en `write(byte[], off, len)`.**
  ```java
  @Override
  public void write(byte[] b, int off, int len) throws IOException {
      if (!suppressCounting) {
          for (int i = off; i < off + len; i++) if (b[i] == LF) lines++;
      }
      super.write(b, off, len);
  }
  ```
  `lines` sigue siendo `volatile int` (lo escribe el hilo del SDK, lo lee el de
  lectura del guard: el acceso por lote no cambia la visibilidad). Una sola
  escritura al flujo destino por respuesta en vez de una por byte.
  Desviación aplicada respecto al diseño original: la escritura es
  `target.write(b, off, len)` sobre una referencia directa al `OutputStream`
  (no `super.write`), porque `FilterOutputStream.write(byte[], off, len)`
  delega byte a byte en `write(int)` y volvería a contar cada LF (doble
  conteo, detectado en la ejecución).

- **D2 — `write(int)` sin cambios.** Se mantiene para cualquier escritor que
  use la API de byte único; su coste es marginal (el SDK y el guard usan
  buffers).

- **D3 — Invariantes a preservar** (cubiertas por `StdioProtocolGuardTest`):
  - Las escrituras directas del guard (con `suppressCounting`) no cuentan.
  - El conteo por `\n` bruto sigue siendo el criterio del hold de EOF.
  - Mismo monitor `out` (el guard escribe `synchronized (out)`).

## Impacto

- Bucle monohilo: sin cambio de semántica; menos trabajo por respuesta grande.
- stdout/stderr: sin cambios (mismos bytes, mismo orden).
- Riesgo: bajo; la regresión es la suite existente (protocolo + guard).
