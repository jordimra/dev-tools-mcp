# Tareas — improve-stdio-guard-batch-writes

- [x] 1.1 Refactor `ResponseLineCounter.write(byte[], off, len)` a conteo por
      lote + escritura única al flujo destino (D1/D2/D3). Test de unidad en
      `StdioProtocolGuardTest`: buffer con N `\n` → conteo correcto; escritura
      con `suppressCounting` → no cuenta; `write(int)` conserva su semántica.
      (Nota: la escritura es directa al flujo destino, no `super.write`,
      porque `FilterOutputStream.write(byte[],off,len)` delega byte a byte en
      `write(int)` y contaría dos veces cada LF.)
- [x] 1.2 `mvn -o test` verde completo (regresión de protocolo:
      `StdioProtocolGuardTest` + `McpServerProtocolTest` + suite; resumen
      pasados/fallados).
