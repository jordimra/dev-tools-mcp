# Proposal

## Why

El núcleo de protocolo (JSON-RPC 2.0 sobre stdio) está implementado a mano (`McpServer.java` + `JsonUtil.java`), duplicando lo que ya ofrece el SDK oficial de Java para MCP (`io.modelcontextprotocol.sdk`, v2.1.0) y arrastrando riesgos del parser casero (R-05, R-10; D-01 corregido en el cambio #1). El usuario pide explícitamente migrar al SDK oficial.

## What Changes

- Se sustituye el bucle JSON-RPC a mano (`McpServer.java`) por el SDK oficial (`io.modelcontextprotocol.sdk:mcp-core` + `mcp-json-jackson2`, v2.1.0) con transporte stdio.
- Nuevo adaptador en el núcleo: `com.example.mcp.Tool` → `SyncToolSpecification` del SDK. Las 30 herramientas **no se modifican** (leen argumentos numéricos como `Number`, compatible con el mapper del SDK).
- Nuevo pre-filtro stdio (`StdioProtocolGuard`): el transporte del SDK cierra la sesión ante líneas no-JSON y responde `-32603` ante `params`/`arguments` no-objeto, en contra de la spec aprobada (`-32700`/`-32602` con sesión viva; D-01, P-06, P-09, P-10, R-05). El pre-filtro replica las semánticas de línea base y solo reenvía líneas válidas.
- **BREAKING (declarado):** `initialize` negocia la versión conforme a la spec MCP (versión del cliente si está soportada —`2024-11-05`…`2025-11-25`—, si no, la máxima soportada `2025-11-25`); la línea base respondía siempre `2025-06-18` (P-01; clientes en `2025-06-18`: respuesta inalterada).
- **Declarado:** `ping`, `tools/list` y `tools/call` se procesan solo tras el handshake completo (`initialize` + `notifications/initialized`); el baseline no gateaba.
- **Declarado:** límite de 16 MB por línea de entrada (límite del SDK): la línea que lo excede responde `-32700` y la sesión continúa (el baseline no tenía límite).
- **Declarado:** los mensajes de error `-32601`/`-32603` pasan a emitirse con el texto del SDK (inglés); códigos y semánticas inalterados.
- `validateToolInputs(false)`: el SDK no valida los argumentos contra el schema; las herramientas conservan su validación propia (argumento requerido ausente → `isError:true`, P-08).
- Se elimina `McpServer.java` (bucle). Se conservan `JsonUtil.java` (uso de negocio en los tools `json`, `com-*` y `template`) y la interfaz `Tool.java`.
- Nuevas dependencias RUNTIME justificadas en design: SDK + transitivas (reactor-core, jackson-databind 2.21.1, json-schema-validator, slf4j-api) + `log4j-slf4j2-impl` 2.23.1 (bridge SLF4J→log4j2, logs a stderr). [APROBACIÓN] fetch único por red al repo Maven local; build offline mantenido.

## Capabilities

### New Capabilities

Ninguna.

### Modified Capabilities

- `protocolo-mcp`: negociación de versión en `initialize`; gateo de `tools/*` tras el handshake completo; límite declarado de 16 MB por línea; mensajes de error `-32601` con el texto del SDK.

## Impact

- Código: `Main.java` (nuevo arranque), nuevas clases de núcleo (fábrica del servidor, adaptador de tools, pre-filtro stdio), `McpServer.java` eliminado; `McpServerProtocolTest` reescrito (mismas garantías P-06/P-09/P-10 + handshake completo).
- `pom.xml`: nuevas dependencias; el fat JAR `target/mcp-server.jar` crece (tamaño a documentar en la verificación).
- Docs/specs: la línea base de `docs/openspec/diagnostico-inicial.md` sigue siendo de referencia; la spec `protocolo-mcp` se actualiza con el delta.

## Fuera de alcance

- Comportamiento de negocio de las 30 herramientas (salidas, límites y quirks Q-01…Q-05 inalterados; Q-02 y la laxitud D-03 se conservan vía el pre-filtro y `JsonUtil`).
- D-02 (glob `find_files`), fixtures PDF/`.doc`, allow-lists/sandboxes (DEC-4), concurrencia (bucle monohilo, R-06 aceptado).
- Nuevas capacidades MCP (prompts, resources, elicitation, structured content).
