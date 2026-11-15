# Tareas — add-request-logging-smoke

- [x] 1.1 `ToolAdapter`: log por petición en stderr (D1: nombre, duración en
      ms, ok/error) manteniendo la semántica actual (éxito → texto; fallo →
      `isError`).
- [x] 1.2 Crear `scripts/smoke.ps1` según D2 (5 comprobaciones, salida
      PASS/FAIL, exit code 0/1, sin red, idempotente).
      Desviaciones aplicadas (verificado por ejecución): 8 comprobaciones
      (existencia del JAR + las 7 del D2); `java` se lanza vía redirecciones de
      `cmd /c` porque el pipe de PowerShell 5.1 corrompe la primera línea de
      stdin; `req.jsonl` se escribe en UTF-8 sin BOM (un BOM invalidaría la
      primera línea JSON-RPC).
- [x] 1.3 Verificación: `mvn -o package -q` (genera el fat JAR) y
      `powershell -File scripts/smoke.ps1` → todas las comprobaciones PASS
      (incluida la línea de registro de `echo` en stderr).
- [x] 1.4 `mvn -o test` verde (suite completa; resumen pasados/fallados).
