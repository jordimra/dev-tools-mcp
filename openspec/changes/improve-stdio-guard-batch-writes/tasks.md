# Tareas — improve-stdio-guard-batch-writes

- [ ] 1.1 Refactor `ResponseLineCounter.write(byte[], off, len)` a conteo por
      lote + `super.write` única (D1/D2/D3). Test de unidad en
      `StdioProtocolGuardTest`: buffer con N `\n` → conteo correcto; escritura
      con `suppressCounting` → no cuenta; `write(int)` conserva su semántica.
- [ ] 1.2 `mvn -o test` verde completo (regresión de protocolo:
      `StdioProtocolGuardTest` + `McpServerProtocolTest` + suite; resumen
      pasados/fallados).
