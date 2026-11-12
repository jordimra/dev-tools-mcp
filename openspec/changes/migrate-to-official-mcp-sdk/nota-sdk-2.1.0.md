# Nota: verificación de API SDK 2.1.0 (tareas 1.3/1.4)

Fetch único ejecutado (2026-11-12) vía `mvn dependency:go-offline`; `mvn -o test-compile` verde offline.
Árbol de dependencias nuevo en `nota-dependencias-tree.txt`.

Firmas verificadas con `javap` sobre `mcp-core-2.1.0.jar` (repo local):

- `McpServer.sync(McpServerTransportProvider)` → `SingleSessionSyncSpecification` (`.build()` → `McpSyncServer`).
- `SyncSpecification`: `serverInfo(String,String)`, `capabilities(ServerCapabilities)`, `validateToolInputs(boolean)`, `tools(SyncToolSpecification...)`, `requestTimeout(Duration)`, `jsonMapper(McpJsonMapper)`, `build()`.
- `McpServerFeatures.SyncToolSpecification(Tool, BiFunction<McpSyncServerExchange, CallToolRequest, CallToolResult>)` (también `builder()`).
- `StdioServerTransportProvider(McpJsonMapper, InputStream, OutputStream)` (+ variante con `inputMaxSize`); `closeGracefully()` → `Mono<Void>`.
- `McpJsonDefaults.getMapper()` / `getSchemaValidator()` (ServiceLoader; `mcp-json-jackson2` provee `JacksonMcpJsonMapperSupplier`).
- `McpSchema.Tool.Builder`: `name(String)`, `inputSchema(Map<String,Object>)`, `description(String)`, `build()`; estático `builder(String, Map)`.
- `McpSchema.ServerCapabilities`: constructores de 6 y 7 args (sin builder propio).
- `McpSchema.ServerCapabilities.ToolCapabilities(Boolean)` — **anidada bajo `ServerCapabilities`** (no en `McpSchema`).
- `McpSchema.CallToolResult.Builder`: `addTextContent(String)`, `textContent(List<String>)`, `isError(Boolean)`, `build()`.
- `McpSchema.CallToolRequest`: `name()`, `arguments()` → `Map<String,Object>` (puede ser null).
- `McpSyncServer`: `close()`, `closeGracefully()`.

## Nota: ajuste de test por consecuencia de la tarea 1.2

`MavenToolTest.pomOwnProject` afirmaba `8 dependencia(s)` del pom propio (conteo
duro). Al añadir las 3 dependencias del SDK (tarea 1.2) el conteo real es 11;
se actualizó el dato del test (el comportamiento de `MavenTool`, parseo XML,
no cambia; plugins: 2, sin cambios). Es la única consecuencia de la tarea 1.2
sobre tests existentes: las acciones `deps`/`run` del tool no asumen tamaño de
repositorio.

## Desajustes con el design (triviales)

1. `ToolCapabilities` se instancia como `new McpSchema.ServerCapabilities.ToolCapabilities(null)` (design D4 la nombraba como `McpSchema.ToolCapabilities`).
2. Nada más: el resto de firmas coincide con el design D1–D5.

## Comportamientos confirmados en el código del SDK (tag v2.1.0)

- Transporte stdio: cierra la sesión ante línea no-JSON / JSON sin forma de mensaje / línea >16 MB → motiva `StdioProtocolGuard` (design D2).
- `tools/call` con `params`/`arguments` no-objeto → excepción → `-32603` (design D2.4 responde `-32602` en el guard).
- Herramienta no registrada → `McpError INVALID_PARAMS` "Tool not found" (el guard responde el formato baseline `isError:true`, design D2.5).
- El `exchange` de la sesión solo se emite al recibir `notifications/initialized`: `ping`/`tools/list`/`tools/call` antes quedan pendientes (gate; spec delta actualizada).
- Negociación de versión: versión del cliente si ∈ `[2024-11-05, 2025-03-26, 2025-06-18, 2025-11-25]`, si no la máxima.
- `ping` → `result:{}`; notificaciones → sin respuesta.

## Semántica verificada en bytecode (tareas 3.1/3.2, javap sobre mcp-core-2.1.0.jar)

Hallazgos que corren el diseño original D4 (ver design.md D4 corregido):

- **`closeGracefully()` es un cierre ACTIVO, no una espera de EOF**:
  `StdioServerTransportProvider.closeGracefully()` delega en
  `session.closeGracefully()` → `isClosing=true` + `onClose` + completar sinks.
  Si se llama tras `build()` (sin haber leído nada) la sesión se muere antes de
  leer la primera línea (reproducido: smoke con stdout vacío).
- **El flujo de EOF es autónomo**: el bucle de lectura
  (`StdioMcpSessionTransport.lambda$startInboundProcessing$4`) al recibir EOF
  (o excepción al leer) ejecuta `isClosing=true`, `session.close()` y
  `inboundSink.complete()`; los flux inbound/outbound disponen sus
  `inboundScheduler`/`outboundScheduler` al terminar.
- **Schedulers no-daemon**: `inboundScheduler`/`outboundScheduler` son
  `Executors.newSingleThreadExecutor()`; el hilo inbound bloqueado en `read()`
  mantiene vivo el JVM hasta el EOF.
- **Carrera `isClosing` (reproducida en smoke)**: el lambda de escritura
  outbound (`lambda$startOutboundProcessing$6`) **omite la escritura si
  `isClosing` es true**; el finally del bucle al EOF lo puede poner antes de
  que el último respuesta se escriba → respuesta final perdida (reproducido:
  `tools/call` sin respuesta). Solución: hold de EOF en `StdioProtocolGuard`
  con `ResponseLineCounter` (design D4).
- **Aserciones de deserialización** (`McpSchema.deserializeJsonRpcMessage` +
  constructores): `method`+`id` → `JSONRPCRequest` con `Assert.hasText(jsonrpc)`,
  `notNull(id)`, `id instanceof String || Integer`, `notNull(method)`;
  `method` sin `id` → `JSONRPCNotification`; `result`/`error` →
  `JSONRPCResponse`; lo demás → IAE. **Cualquier fallo de deserialización o de
  procesamiento cierra la sesión** (el bucle la loguea y termina) → motiva la
  normalización `jsonrpc` y la validación de `id` en el guard (design D2.7/D2.8).
- Envolventes con claves desconocidas: `@JsonIgnoreProperties(ignoreUnknown=true)`
  en `JSONRPCRequest` → no cierran sesión.
- `McpSchema.CallToolResult.Builder` inicializa `isError = Boolean.FALSE`
  (verificado en bytecode) → el `isError:false` del baseline se conserva sin
  set explícito en `ToolAdapter`.
- El transporte escribe cada respuesta como `synchronized(out) { write(json);
  write("\n"); flush(); }` (UTF-8; los CR/LF del payload quedan escapados por
  Jackson) → base del conteo de líneas del hold de EOF.
- `McpAsyncServer` loguea INFO `Client initialize request …` vía SLF4J al
  handshake (sale por stderr con el bridge log4j2; stdout sigue limpio).
