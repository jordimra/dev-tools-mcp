# Tasks

> Protocolo (operations/apply de `openspec/config.yaml`): ejecutar `mvn test` tras cada tarea y no avanzar con tests rojos; resúmenes de tests concisos (pasados/fallados + salida relevante). Tests: JUnit 5 en `src/test/java/com/example/mcp/`, fixtures sintéticos en `@TempDir`, sin red, sin datos reales del usuario.

## 1. Infraestructura de tests y línea base (DEC-1/DEC-2/DEC-5)

- [x] 1.1 Añadir a `pom.xml` JUnit 5 (jupiter 5.11.0, scope `test`) y maven-surefire-plugin 3.2.5, y verificar con `mvn -o package` que el build offline sigue siendo exitoso (DEC-5; sin dependencias de runtime).
- [x] 1.2 Corregir D-01 en `McpServer` (validar que `params` y `arguments` son objetos → error JSON-RPC `-32602`, y `try/catch` defensivo en el dispatch para que ninguna excepción mate el proceso) con tests de regresión P-09/P-10 (`arguments:["x"]` y `params:[1]` → `-32602` y un `ping` posterior responde), y verificar que `mvn test` queda verde.
- [x] 1.3 Corregir D-02 en `FileTool.findFiles` (conversor glob→regex carácter a carácter en sustitución de `Pattern.quote(pat).replace(...)`, FileTool.java:357-358) con tests de regresión F-06 (`*.txt` encuentra `filetest.txt`) y F-07 (regex `.*\.txt` sigue funcionando), y verificar que `mvn test` queda verde.

## 2. Helper compartido de procesos externos (design D2)

- [x] 2.1 Implementar `ExternalProcess` en `com.example.mcp` (argv por lista, timeout con `destroyForcibly()`, stdout/stderr separados, decodificación UTF-8 explícita, exit code) con tests (`cmd /c echo` captura stdout y exit 0; timeout sobre `ping -n 5 127.0.0.1` con 1 s), marcados `@EnabledOnOs(OS.WINDOWS)`, y verificar que `mvn test` queda verde.

## 3. Utilidades puras: `datetime`, `encoding`, `hash`

- [x] 3.1 Implementar `DateTimeTool` (`now`, `convert`, `format`, `diff`) registrándola en `Main.java`, con tests de las 4 acciones (zona inválida, entrada no parseable con formatos listados, `diff` 3d/6h/30m), y verificar `mvn test` verde y que `tools/list` incluye `datetime` (smoke JSONL).
- [x] 3.2 Implementar `EncodingTool` (`base64`, `url`, `hex`, `charset`) registrándola en `Main.java`, con tests (round-trip base64 con acentos, base64 inválido, charset windows-1252→UTF-8, charset no soportado, truncado 50 000), y verificar `mvn test` verde.
- [x] 3.3 Implementar `HashTool` (`hash`, `hmac`) registrándola en `Main.java`, con tests (vector SHA-256 de `"hola"`, hash de fichero en `@TempDir`, fichero inexistente → `isError` con la ruta, algoritmo no soportado, vector HMAC, clave ausente), y verificar `mvn test` verde.

## 4. Datos/documentos: `csv`, `json`, `xml`, `properties`

- [x] 4.1 Implementar `CsvTool` (`read`, `filter`, `write`) registrándola en `Main.java`, con tests (cabecera, campos entre comillas, truncado 500 filas, filtro de igualdad, 0 filas sin error, write UTF-8, existente sin `overwrite` → error), y verificar `mvn test` verde.
- [x] 4.2 Implementar `JsonTool` (`parse`, `format`, `jsonpath`, `validate`) registrándola en `Main.java`, con tests (pretty-print, JSON inválido con posición, `$[0].nombre`, sin coincidencias → array vacío, sintaxis no soportada → error, violación `required` con JSON pointer, keyword desconocida → error), y verificar `mvn test` verde.
- [x] 4.3 Implementar `XmlTool` (`parse`, `format`, `xpath`, `validate`) registrándola en `Main.java`, con tests (formateo, documento mal formado con línea/columna, `//producto/precio`, XPath inválido, XSD válido e inválido con línea del error), y verificar `mvn test` verde.
- [x] 4.4 Implementar `PropertiesTool` (`read`, `set`, `delete`) registrándola en `Main.java`, con tests (.properties con línea, .ini por secciones, formato no reconocido → error sugiriendo `format`, upsert in situ, delete inexistente idempotente), y verificar `mvn test` verde.

## 5. `diff`, `template`, `zip` (portables)

- [x] 5.1 Implementar `DiffTool` (`compare`, `patch`, `apply`) registrándola en `Main.java`, con tests (idénticas → 0 diferencias, líneas `+`/`-` con recuento, truncado 2000, patch unificado con `---`/`+++`/`@@`, apply exitoso con recuento de hunks, apply que no aplica → error y fichero intacto), y verificar `mvn test` verde.
- [x] 5.2 Implementar `TemplateTool` (`render`) registrándola en `Main.java`, con tests (sustitución simple, escape HTML vs `{{&v}}`, variable ausente → vacía, iteración de array con `.`/`{{index}}`, sección inversa, sección sin cerrar → error, `data` no JSON → error), y verificar `mvn test` verde.
- [x] 5.3 Implementar `ZipTool` (`create`, `list`, `extract`) registrándola en `Main.java`, con tests (crear de directorio recursivo, existente sin `overwrite` → error, listar .jar, archivo corrupto → error, extract a `dest` nuevo, entrada `../malware.txt` rechazada sin escribir fuera — spec `zip`), y verificar `mvn test` verde.

## 6. Herramientas de Windows (tests `@EnabledOnOs(OS.WINDOWS)`, solo lecturas salvo lo indicado)

- [x] 6.1 Implementar `GitTool` (`log`, `diff`, `status`, `blame`, `stash`, `branch`) vía `ExternalProcess`, registrándola en `Main.java`, con tests sobre repo sintético (`git init` + commit en `@TempDir`: log 20 por defecto, truncado 200, status limpio, rama creada, pop sin stash → error) y ruta no-repo → error, y verificar `mvn test` verde.
- [x] 6.2 Implementar `MavenTool` (`run`, `pom`, `deps`) vía `ExternalProcess`, registrándola en `Main.java`, con tests (`pom` sobre el propio proyecto, `deps` de `sqlite-jdbc` en el repo local, `run` con `goal:validate` sobre proyecto sintético en `@TempDir`, `mvn` ausente no simulable → se cubre el error de ruta sin `pom.xml`), y verificar `mvn test` verde.
- [x] 6.3 Implementar `ClipboardTool` (`get`, `set`) vía `ExternalProcess` (PowerShell `-NoProfile -NonInteractive`), registrándola en `Main.java`, con tests de round-trip `set`→`get` con acentos que **restauran el portapapeles original en `finally`**, y verificar `mvn test` verde.
- [x] 6.4 Implementar `ProcessTool` (`list`, `kill`, `ports`) vía `ExternalProcess`, registrándola en `Main.java`, con tests (listado, filtro por nombre, puertos, `kill` de un `ping` lanzado por el propio test y PID desconocido → error), y verificar `mvn test` verde.
- [x] 6.5 Implementar `RegistryTool` (`list`, `get`) vía `ExternalProcess` (`reg query`), registrándola en `Main.java`, con tests (listado de `HKCU\Software`, valor inexistente → error con la ruta, y test que el `inputSchema` no expone acciones de escritura), y verificar `mvn test` verde.
- [x] 6.6 Implementar `ServiceTool` (`list`, `start`, `stop`) vía `ExternalProcess` (`sc.exe`), registrándola en `Main.java`, con tests (listado, filtro `state:RUNNING`, servicio inexistente → error, y test que el `inputSchema` no expone install/remove); el `start`/`stop` real queda para la verificación manual 7.2, y verificar `mvn test` verde.

## 7. Integración y verificación final

- [x] 7.1 Smoke de integración: `mvn package` y sesión JSONL (initialize, `tools/list` con las 25 herramientas y sus `inputSchema`, llamada de muestra de al menos una herramienta de cada grupo, `tools/call` con `arguments` no-objeto → `-32602` y sesión viva), verificando que stdout solo contiene JSON-RPC válido y los logs van a stderr.
- [x] 7.2 [APROBACIÓN] Verificación manual de mutaciones reales (elegir con el usuario el servicio/proceso objetivo): `service start`/`service stop` sobre un servicio real y `process kill` sobre un proceso no propio, comprobando el estado resultante y el mensaje de error por falta de privilegios; registrar el resultado en la rama de revisión.

  **Resultado de la verificación (2026-11-06, aprobado por el usuario: W32Time + ping externo):**
  - `service start`/`service stop` sobre `W32Time` (servicio real, por defecto STOPPED): `isError:true` con
    «acceso denegado (requiere privilegios de administrador)» — contexto sin elevación; estado final de
    W32Time: STOPPED (sin mutación aplicada, nada que restaurar).
  - `process kill` sobre `ping` lanzado externamente (PID 26964, no hijo del servidor): éxito,
    «Proceso terminado (PID 26964)» y proceso confirmado muerto.
  - `process kill` sobre PID 4 (System): `isError:true` con «acceso denegado (el proceso puede ser del
    sistema o requerir otro nivel de privilegios)».
  - La rama de éxito de `service start`/`stop` (servicio realmente mutado) no se ejercitó al no haber
    contexto elevado; queda cubierta por diseño (misma vía `Start-Service`/`Stop-Service`) y por los tests
    de error paths de `ServiceToolTest`.

## Workflow follow-up

- Archivar el change tras la revisión (`openspec archive add-tool-suite`), aplicando la guía de archive de `openspec/config.yaml`: comprobar que la línea base de caracterización sigue coincidiendo con el código salvo los cambios aprobados por este change, y resumir el resultado.
