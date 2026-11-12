# Tasks

## 1. Línea base y dependencias

- [x] 1.1 Commit del estado actual (precedente DEC-8) y verificar con `git log` que el commit base existe
- [x] 1.2 Añadir a `pom.xml` las dependencias de design D7 (`io.modelcontextprotocol.sdk:mcp-core:2.1.0`, `io.modelcontextprotocol.sdk:mcp-json-jackson2:2.1.0`, `org.apache.logging.log4j:log4j-slf4j2-impl:2.23.1`) con comentario de justificación y verificar el pom con `mvn -q validate`
- [x] 1.3 [APROBACIÓN] Fetch único de dependencias con red (`mvn dependency:go-offline`) y volcar `mvn dependency:tree` como nota del cambio; verificar después que `mvn -o compile` resuelve todo offline
- [x] 1.4 Verificar las firmas reales del SDK 2.1.0 desde el repositorio local (`javap` sobre los JAR: `McpServer.sync`, `McpServerFeatures.SyncToolSpecification`, `StdioServerTransportProvider`, `McpJsonDefaults`, `McpSchema.Tool`/`ServerCapabilities`/`ToolCapabilities`) y anotar cualquier desajuste con el design D2–D4 antes de escribir código

## 2. Núcleo: pre-filtro, adaptador y fábrica

- [x] 2.1 Implementar `StdioProtocolGuard` (design D2: parseo con `JsonUtil`, respuestas `-32700`/`-32600`/`-32602`, error de herramienta inexistente `isError:true`, normalización, límite 16 MB, escritura sincronizada por línea) con su suite `StdioProtocolGuardTest` (JUnit 5, una prueba por comportamiento de D2) y verificar con `mvn -o test -Dtest=StdioProtocolGuardTest`
- [x] 2.2 Implementar el adaptador `Tool` → `SyncToolSpecification` (design D3: schema tal cual, `CallToolResult` de texto, `isError:true` + log stderr ante excepción, `arguments` nulo permitido, serialización de ejecuciones por lock) con su suite `ToolAdapterTest` y verificar con `mvn -o test -Dtest=ToolAdapterTest`
- [x] 2.3 Implementar la fábrica del servidor (design D4: `StdioServerTransportProvider` con guard, `McpServer.sync(...).serverInfo("dev-tools-mcp","1.0.0").capabilities(tools).validateToolInputs(false).tools(...)`) y verificar que `mvn -o compile` es verde

## 3. Punto de entrada y fin de sesión

- [x] 3.1 Reescribir `Main` (arranque vía fábrica, espera en `transport.closeGracefully().block()`, log `[MCP] Servidor finalizado.` en stderr, `server.close()`), eliminar la redirección manual de `System.out` y borrar `McpServer.java`; verificar con `mvn -o package` verde
- [x] 3.2 Smoke stdio del fat JAR con sesión completa (initialize + `notifications/initialized` + `tools/list` + `tools/call` echo, fichero en scratch) y verificar: respuestas en stdout, logs solo en stderr, y `exit code 0` inmediato al cerrar stdin (si el JVM no termina, aplicar el fallback de design R2 y repetir)

## 4. Tests de caracterización del protocolo

- [ ] 4.1 Reescribir `McpServerProtocolTest` (sesiones stdio contra el servidor SDK): handshake con los 3 escenarios de negociación de la spec delta, gate de `ping`/`tools/*` antes de `notifications/initialized` (sin respuesta de éxito) y `ping` tras el handshake → `{}`; verificar con `mvn -o test -Dtest=McpServerProtocolTest`
- [ ] 4.2 Regresión D-01 y robustez en el mismo test: línea no-JSON → `-32700` con `id:null` y la siguiente petición responde (P-06); `arguments:["x"]` → `-32602` y sesión viva (P-09); `params:[1]` → `-32602` y sesión viva (P-10); herramienta inexistente → `isError:true` "Herramienta no encontrada"; método desconocido → `-32601` con el nombre; verificar que cada escenario de la spec delta tiene su prueba y `mvn -o test -Dtest=McpServerProtocolTest` es verde
- [ ] 4.3 Prueba de límite de línea >16 MB → `-32700` con `id:null` y sesión continúa (línea sintética, sin datos reales); verificar con `mvn -o test` de la suite de protocolo

## 5. Verificación de integración

- [ ] 5.1 Suite completa `mvn -o test` (protocolo + 30 tools) verde sin tocar tests de herramientas; registrar el resultado (pasados/fallados)
- [ ] 5.2 `mvn -o package` y smoke final con el cliente habitual (handshake + `echo`, `file` sobre scratch, `sqlite`); documentar el tamaño final del fat JAR y confirmar que stdout no contiene logs
- [ ] 5.3 Cotejar cada scenario de la spec delta (`specs/protocolo-mcp/spec.md`) con su prueba y el comportamiento observado en el smoke, y anotar discrepancias en el resumen del cambio

## Workflow follow-up

- Archivar el cambio tras la revisión del usuario (con `openspec archive`), aplicando la guía de `archive` de `openspec/config.yaml`.
- Comprobar que la línea base de caracterización sigue coincidiendo con el código, salvo los cambios aprobados por este change.
