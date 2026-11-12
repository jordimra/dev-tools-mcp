# Design

## Context

Servidor MCP tools-only sobre stdio (Java 21, fat JAR). Núcleo actual: `Main` → `McpServer` (bucle JSON-RPC a mano) → `Tool` (30 herramientas) + `JsonUtil` (parser/serializador propio, también usado por los tools `json`, `com-*` y `template`). Restricciones: stdout exclusivo del protocolo (logs a stderr), build offline (`mvn -o`), bucle monohilo aceptado (R-06), quirks congelados Q-01…Q-05. Ver propuesta para el porqué.

Hallazgos clave de la inspección del SDK oficial v2.1.0 (`io.modelcontextprotocol.sdk`, fuentes verificadas en el tag `v2.1.0`):

- El transporte stdio **cierra la sesión** (equivalente a EOF) ante una línea que no sea JSON, un JSON sin forma de mensaje, o una línea >16 MB; no responde `-32700`.
- `tools/call` con `params`/`arguments` no-objeto → error `-32603` (no el `-32602` que exige la spec aprobada, D-01/P-09/P-10).
- Herramienta no registrada → error JSON-RPC `-32602` (el baseline responde `isError:true` "Herramienta no encontrada: …").
- `ping`/`tools/list`/`tools/call` antes de `notifications/initialized` quedan sin atender hasta el `requestTimeout` (el exchange solo se emite al recibir la notificación; únicamente `initialize` se atiende antes).
- Negociación de versión: responde la versión del cliente si está en `[2024-11-05, 2025-03-26, 2025-06-18, 2025-11-25]`, si no la máxima.
- `McpSchema.Tool.inputSchema` es `Map<String,Object>` (misma forma que `Tool.inputSchema()`); el handler de tool es `BiFunction<McpSyncServerExchange, CallToolRequest, CallToolResult>`; el builder expone `jsonMapper`, `capabilities`, `validateToolInputs`, `serverInfo`.
- El transporte stdio lee/escribe UTF-8 explícito, una línea por mensaje, con flush.

## Goals / Non-Goals

**Goals:**
- Protocolo delegado al SDK oficial 2.1.0 (handshake, dispatch, framing), conservando las semánticas de robustez aprobadas (D-01: `-32602`/`-32700` con sesión viva; Q-02/D-03; errores de herramienta como `isError:true`).
- Cero cambios en las 30 herramientas y en `JsonUtil`.
- Build offline tras un fetch único de dependencias.

**Non-Goals:**
- Cambiar comportamiento de negocio de los tools, añadir capacidades MCP nuevas (prompts/resources/elicitation), paralelizar el procesamiento de herramientas (se mantiene la serialización del baseline), allow-lists (DEC-4).

## Decisions

### D1. SDK: `mcp-core` + `mcp-json-jackson2` v2.1.0 (Jackson 2)
Artefactos: `io.modelcontextprotocol.sdk:mcp-core:2.1.0` y `io.modelcontextprotocol.sdk:mcp-json-jackson2:2.1.0`.
- **Alternativa `mcp` (bundle con Jackson 3)**: descartada — introduciría `tools.jackson` (nuevo grupo de dependencias, API menos extendida) sin ventaja para un servidor stdio simple.
- **Alternativa serie 1.x (1.1.5)**: descartada — línea legacy frente a la 2.x estable (oct-2026), con conformance server 40/40 y mantenimiento activo con Spring AI.
- `mcp-json-jackson2` usa `jackson-databind 2.21.1` (el repo local tiene 2.17.2 → entra en el fetch único). `jakarta.servlet-api` es `provided` en `mcp-core` y no entra en el fat JAR.

### D2. Pre-filtro stdio (`StdioProtocolGuard`) para conservar la línea base aprobada
Clase nueva (núcleo): `InputStream` envoltorio sobre `System.in` que el transporte del SDK lee a través de él. Por línea (UTF-8, `BufferedReader`):
1. Parsea con **`JsonUtil`** (parser del baseline; conserva Q-02 trailing garbage, D-03 laxitud y claves duplicadas). Si falla → responde `-32700` con `id:null` a stdout real y **continúa** (spec `protocolo-mcp` "Errores de sintaxis JSON").
2. No es objeto → se descarta (sin respuesta), igual que el baseline (CCE capturada y sesión viva).
3. Objeto con `id` no nulo y sin `method` → `-32600` "Falta 'method'" (mensaje del baseline).
4. `tools/call` con `params` o `params.arguments` no-objeto → `-32602` con el mensaje del baseline (spec "Parámetros de tipo incorrecto…", D-01) y la sesión continúa.
5. `tools/call` con `name` no registrada → resultado `isError:true` "Herramienta no encontrada: <name>" (spec "Errores a nivel de herramienta"; el guard conoce los nombres registrados, los recibe del `Main`).
6. Objeto con `method` e `id` explícitamente `null` → se descarta (el SDK cerraría la sesión; el baseline lo trataba como notificación sin respuesta).
7. **Normalización `jsonrpc`** (hallazgo 2.1.0): ausente, nula, vacía o no-string → `"2.0"` (el SDK aserciona `Assert.hasText(jsonrpc)` en `JSONRPCRequest`; un fallo de deserialización cerraría la sesión). El baseline no la requería.
8. **Validación de `id`** (hallazgo 2.1.0): en peticiones, string o entero en rango int (`JsonUtil` parsea enteros como `Long`; Jackson enlaza como `Integer`). De lo contrario → `-32600` "Invalid Request: 'id' debe ser string o entero" + sesión viva (D-01; el SDK aserciona `id instanceof String || Integer`).
9. Resto → se **normaliza** con `JsonUtil.toJson` (línea limpia, sin garbage) y se reenvía al transporte.
10. Línea >16 MB → `-32700` + continúa (nuevo límite declarado; evita el cierre de sesión del SDK).

Los errores del guard se escriben al mismo objeto `OutputStream` que recibe el SDK (ver D4: `ResponseLineCounter`), con `synchronized` sobre ese objeto y una línea completa por escritura → no se entrelazan líneas (el SDK hace lo mismo al escribir sus respuestas).
- **Alternativa SDK puro** (acechar `-32603`/cierre de sesión): descartada — viola requisitos aprobados (D-01/P-06/P-09/P-10) que solo el cambio actual podría modificar.
- **Alternativa reescribir el transporte**: descartada — duplicaría el framing del SDK; el guard es delgado (~150 líneas) y delega todo lo demás.

### D3. Adaptador `Tool` → `SyncToolSpecification` (cero cambios en los tools)
Clase nueva (núcleo): por cada `Tool` se construye `McpSchema.Tool` (name, description, `inputSchema` tal cual) y un handler que:
- Serializa la ejecución con un `synchronized` sobre una lock única del adaptador (mantiene la semántica del bucle monohilo: una `tools/call` bloquea las siguientes, R-06).
- `try { tool.execute(req.arguments()) }` → `CallToolResult` con `addTextContent(out)` (`isError:false`); `catch (Exception e)` → `addTextContent(e.getMessage())` + `isError(true)` y log a stderr (spec "Errores a nivel de herramienta"; `arguments` nulo se pasa nulo, como en el baseline).
- Compatibilidad numérica verificada: los 30 tools leen enteros vía `((Number) v).intValue()` / `instanceof Number` → indifferentes a `Integer`/`Long` del mapper del SDK.

### D4. Arranque y fin de sesión (semántica 2.1.0 verificada en bytecode)
`McpServerFactory.create(stdin, stdout, tools, onDrained)`: construye `StdioProtocolGuard` y `StdioServerTransportProvider(McpJsonDefaults.getMapper(), guard, guard.output())` — el transporte escribe sobre el **mismo** `ResponseLineCounter` que las escrituras directas del guard (mismo monitor, R3). `McpServer.sync(transport).serverInfo("dev-tools-mcp","1.0.0").capabilities(new ServerCapabilities(null,null,null,null,null,new ToolCapabilities(null))).validateToolInputs(false).tools(specs).build()`.

Semántica verificada en bytecode (javap sobre `mcp-core-2.1.0`, ver `nota-sdk-2.1.0.md`):
- Tras `build()` el transporte arranca a leer **de inmediato** en un hilo no-daemon propio (`Executors.newSingleThreadExecutor()`); ese hilo bloqueado en `read()` mantiene el JVM vivo mientras stdin no llegue a EOF.
- **`closeGracefully()` es un cierre ACTIVO, no una espera de EOF**: `session.closeGracefully()` → `isClosing=true` + completar sinks. Llamarlo antes del EOF mata la sesión sin leer (el diseño original D4, corregido por hallazgo).
- El flujo de fin de sesión es **autónomo**: al llegar EOF el finally del bucle de lectura pone `isClosing`, hace `session.close()` y completa `inboundSink`; los flux disponen sus schedulers al terminar → el JVM puede salir.
- **Carrera detectada (smoke)**: el lambda de escritura outbound **omite la escritura si `isClosing` es true**; el finally del bucle (al EOF) lo puede poner antes de que el hilo outbound escriba la última respuesta → la respuesta final se pierde.
- **Solución — hold de EOF en el guard**: el guard cuenta las **respuestas garantizadas** y las líneas escritas por el SDK (`ResponseLineCounter`: un `'\n'` bruto por respuesta; el SDK escribe `json + "\n"` dentro de `synchronized(out)` y Jackson no emite CR/LF sin escapar). Garantizadas = `initialize` (siempre), peticiones con `id` reenviadas tras `notifications/initialized`, y —solo si esta notificación llegó al fin— las reenviadas antes (el SDK las retiene hasta el exchange; sin `initialized` nunca responden y esperarlas haría el hold caducar siempre). Al detectar EOF, el guard **retiene el EOF** hasta `escritas >= garantizadas` (timeout ~5 s con aviso a stderr), invoca `onDrained` y entrega el EOF al SDK.
- `Main`: latch sobre `onDrained` → `transport.closeGracefully().block()` (limpieza de schedulers) → `server.close()` → log `[MCP] Servidor finalizado.` a stderr y exit 0 (spec "Fin de sesión por EOF"). Verificado: smoke de 4 líneas → 3 respuestas + exit 0 en ~650 ms.
- `new ToolCapabilities(null)` → serializa `{"tools":{}}` (NON_ABSENT), forma idéntica al baseline P-01.
- **Alternativa `Thread.currentThread().join()`**: descartada — los schedulers no-daemon dejarían el JVM vivo tras el EOF.
- **Alternativa esperar `outboundSink` completo**: no expuesto por la API pública; el conteo de líneas en el guard es directo y no depende de internals.

### D5. `validateToolInputs(false)`
El SDK no valida `arguments` contra el `inputSchema`; cada tool conserva su validación propia (argumento requerido ausente → `isError:true` "Falta el argumento 'x'", baseline P-08 y specs de tools). La alternativa (validación SDK) cambiaría el comportamiento congelado de decenas de escenarios de specs de tools. El artifact `mcp-json-jackson2` carga el validador por defecto en build (`McpJsonDefaults.getSchemaValidator()`), de modo que la dependencia `com.networknt:json-schema-validator` queda presente aunque se desactive.

### D6. Logs
SDK loguea vía SLF4J. Se añade `org.apache.logging.log4j:log4j-slf4j2-impl:2.23.1` (bridge SLF4J→log4j2, misma versión que el `log4j-core` ya presente): las logs del SDK salen por el `log4j2.xml` existente (appender SYSTEM_ERR, nivel info) → stdout sigue exclusivo del protocolo. Se elimina el `System.setOut(utf8)` manual de `Main` (el transporte escribe UTF-8 explícito); se conserva el log de arranque en stderr.
- **Alternativa `slf4j-simple`/`slf4j-jdk14`**: descartadas — introducirían un segundo sistema de logging o requerirían configuración propia, cuando ya existe `log4j2.xml` probado.

### D7. Dependencias y build offline (justificación explícita)
Nuevas dependencias RUNTIME (todas justificadas por la migración al SDK oficial, petición expresa del usuario):
- `io.modelcontextprotocol.sdk:mcp-core:2.1.0`, `io.modelcontextprotocol.sdk:mcp-json-jackson2:2.1.0` (SDK).
- `org.apache.logging.log4j:log4j-slf4j2-impl:2.23.1` (bridge D6).
- Transitivas (declara Maven; el fetch las cubre): `io.projectreactor:reactor-core` + `org.reactivestreams:reactive-streams` (núcleo reactiva del SDK), `com.fasterxml.jackson.core:jackson-databind:2.21.1` (+ `jackson-core`/`jackson-annotations` 2.21.x), `com.networknt:json-schema-validator` (var. Jackson 2) + sus transitivas, `org.slf4j:slf4j-api` (≥2.0.16; el repo local tiene 2.0.17/2.0.18).
- **Verificado ausente del repo Maven local** (2026-11-12): `mcp-*`, `reactor-core`, `reactive-streams`, `json-schema-validator`, `jackson ≥2.21`, `log4j-slf4j2-impl`. ⇒ Tarea [APROBACIÓN]: fetch único con red (`mvn dependency:go-offline` + `mvn dependency:tree` documentado); a partir de ahí `mvn -o package`/`mvn -o test` verdes (constreña offline mantenida).

### D8. Tests
`McpServerProtocolTest` se reescribe sobre el servidor SDK (misma técnica: redirección de `System.in/out` antes de construir; sesiones stdio completas). Cubre: handshake (negociación, 3 escenarios de la spec delta), gate de `tools/*` tras `notifications/initialized`, `ping` antes y tras handshake, P-06 (`-32700` + sesión viva), P-09/P-10 (`-32602` + sesión viva), herramienta inexistente (`isError:true`), línea >16MB (`-32700` + continúa), EOF → finalización limpia. Los tests por herramienta no tocan (llaman a las clases directamente) y deben seguir verdes sin modificación.

## Risks / Trade-offs

- [R1 `tools/*` antes de `notifications/initialized` queda pendiente hasta el `requestTimeout`] → cliente que omita la notificación no obtendrá respuesta; es el flujo estándar MCP (todo cliente compliant envía `initialized`); la spec delta lo declara (requirement "Gateo…").
- [R2 salida del JVM en EOF — RESUELTO] → hallazgo: `closeGracefully()` es un cierre activo (no espera) y el flujo de EOF es autónomo; el hold de EOF del guard (D4) evita la carrera `isClosing` que hacía perder la última respuesta. Verificado con smoke real (exit 0, ~650 ms, 3/3 respuestas).
- [R3 carrera de escritura stdout guard/SDK] → sincronización por línea sobre el mismo objeto `ResponseLineCounter` (el guard y el SDK comparten monitor); cada escritura es una línea completa; los tests del guard (incluidos los del hold) lo cubren.
- [R4 deriva de API del SDK 2.x] → versión fijada en 2.1.0; la primera tarea de implementación compila contra el SDK y detecta cualquier desajuste de firmas antes de escribir lógica.
- [R5 crecimiento del fat JAR y conflictos `module-info` en la assembly] → se documenta el tamaño final en la verificación; los warnings de `module-info` son inofensivos.
- [R6 el guard bufferiza líneas enteras en memoria] → igual que el baseline (`BufferedReader.readLine`); el límite de 16 MB acota el caso extremo.
- [R7 dos `tools/call` simultáneos se serializan en el adaptador, no en el bucle del baseline] → observable solo con cliente que envíe peticiones superpuestas; la serialización por lock conserva la garantía de "una llamada bloquea las demás" (R-06).

## Migration Plan

1. Commit del estado actual (precedente DEC-8) antes de tocar código.
2. [APROBACIÓN] Fetch único de dependencias + `mvn -o` verde.
3. Implementación núcleo (guard → adaptador → fábrica → `Main`) y eliminación de `McpServer.java`.
4. Reescritura de `McpServerProtocolTest` + `mvn test` + smoke stdio (`Get-Content req.jsonl … | java -jar target\mcp-server.jar`).
5. Rollback: revertir el commit; las dependencias nuevas quedan inertes en el repo local.
