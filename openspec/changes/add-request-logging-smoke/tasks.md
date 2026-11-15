# Tareas — add-request-logging-smoke

- [ ] 1.1 `ToolAdapter`: log por petición en stderr (D1: nombre, duración en
      ms, ok/error) manteniendo la semántica actual (éxito → texto; fallo →
      `isError`).
- [ ] 1.2 Crear `scripts/smoke.ps1` según D2 (5 comprobaciones, salida
      PASS/FAIL, exit code 0/1, sin red, idempotente).
- [ ] 1.3 Verificación: `mvn -o package -q` (genera el fat JAR) y
      `powershell -File scripts/smoke.ps1` → todas las comprobaciones PASS
      (incluida la línea de registro de `echo` en stderr).
- [ ] 1.4 `mvn -o test` verde (suite completa; resumen pasados/fallados).
