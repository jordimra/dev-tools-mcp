# Spec Delta — protocolo-mcp

## MODIFIED Requirements

### Requirement: Handshake de inicialización
El servidor SHALL responder a `initialize` con `protocolVersion` igual a la versión propuesta por el cliente si figura entre las soportadas (`2024-11-05`, `2025-03-26`, `2025-06-18`, `2025-11-25`), y en caso contrario con la máxima soportada (`2025-11-25`), junto con `capabilities.tools` y `serverInfo` (`dev-tools-mcp` / `2.0.0`). (Fuente: línea base, diagnóstico §2.1 P-01; comportamiento nuevo declarado en la propuesta migrate-to-official-mcp-sdk: negociación conforme a la spec MCP en el SDK oficial 2.1.0. Los clientes que proponen `2025-06-18` reciben la misma respuesta que en la línea base, salvo la versión del servidor, elevada a `2.0.0` por el cambio mayor que supone la migración al SDK oficial.)

#### Scenario: initialize con parámetros vacíos
- **WHEN** el cliente envía `{"id":1,"method":"initialize","params":{}}`
- **THEN** la respuesta es un resultado JSON-RPC 2.0 con `protocolVersion:"2025-11-25"`, `capabilities.tools` y `serverInfo:{name:"dev-tools-mcp",version:"2.0.0"}`

#### Scenario: cliente propone otra versión de protocolo
- **WHEN** el cliente envía `initialize` con `params.protocolVersion` soportada (p. ej. `"2025-06-18"`)
- **THEN** el servidor responde con esa misma versión propuesta (negociación conforme a la spec MCP; para clientes en `2025-06-18` la respuesta es idéntica a la línea base)

#### Scenario: cliente propone una versión no soportada
- **WHEN** el cliente envía `initialize` con `params.protocolVersion` distinto de las versiones soportadas
- **THEN** el servidor responde con `protocolVersion:"2025-11-25"` (la máxima soportada)

### Requirement: Métodos no soportados
El servidor SHALL responder el error JSON-RPC `-32601` a cualquier método no implementado (p. ej. `prompts/*`, `resources/*`), con un mensaje que incluya el nombre del método. El texto del mensaje lo emite la librería SDK (`Method not found: <método>`). (Fuente: línea base, diagnóstico §2.1 P-06 — código y semántica conservados; el texto del mensaje pasa a ser el del SDK, declarado en la propuesta migrate-to-official-mcp-sdk.)

#### Scenario: método desconocido con id
- **WHEN** el cliente envía `{"id":7,"method":"metodo_desconocido"}`
- **THEN** la respuesta es un error JSON-RPC `code:-32601` cuyo mensaje contiene `metodo_desconocido`

## ADDED Requirements

### Requirement: Gateo de operaciones tras el handshake
El servidor SHALL procesar `ping`, `tools/list` y `tools/call` únicamente tras el handshake completo (`initialize` + `notifications/initialized`); antes no devolverá respuesta de éxito para esas peticiones. `initialize` no está sujeta al gateo. (Fuente: requirement nuevo declarado en la propuesta migrate-to-official-mcp-sdk; sesión del SDK 2.1.0 verificada. Línea base, diagnóstico §2.1: sin gateo.)

#### Scenario: tools/list antes del handshake
- **WHEN** el cliente envía `tools/list` sin haber enviado antes `initialize` ni `notifications/initialized`
- **THEN** el servidor no devuelve un resultado que contenga la lista de herramientas

#### Scenario: tools/list tras el handshake completo
- **WHEN** el cliente envía `initialize`, luego `notifications/initialized` y luego `tools/list`
- **THEN** el resultado contiene el array `tools` con las 30 herramientas y su `inputSchema`

#### Scenario: ping tras el handshake completo
- **WHEN** el cliente completa el handshake y envía `{"id":1,"method":"ping"}`
- **THEN** el resultado es `{}`

### Requirement: Forma del sobre JSON-RPC (compatibilidad SDK)
El servidor SHALL tratar como válidas las peticiones cuyo campo `jsonrpc` falta, es nulo, vacío o no es un string (se normaliza a `"2.0"` internamente, conservando la laxitud de la línea base), y SHALL responder el error `-32600` con sesión viva a las peticiones cuyo `id` no es un string ni un entero. (Fuente: requirement nuevo declarado en la propuesta migrate-to-official-mcp-sdk; requisito de deserialización del SDK 2.1.0 — sin el pre-filtro el fallo cerraría la sesión, violando D-01.)

#### Scenario: petición sin campo jsonrpc
- **WHEN** el cliente envía `{"id":1,"method":"ping"}` (sin `jsonrpc`) tras el handshake
- **THEN** el servidor responde el resultado de `ping` normalmente (el campo se normaliza a `"2.0"`)

#### Scenario: id de tipo no soportado
- **WHEN** el cliente envía `{"id":3.5,"method":"ping"}` (id ni string ni entero)
- **THEN** la respuesta es un error JSON-RPC `code:-32600` y la sesión continúa (la siguiente petición se atiende)

### Requirement: Límite de longitud de línea de entrada
El servidor SHALL responder el error `-32700` con `id:null` a cualquier línea de entrada que exceda 16 MB de longitud (límite del transporte del SDK) y SHALL seguir procesando el resto de la sesión. (Fuente: requirement nuevo declarado en la propuesta migrate-to-official-mcp-sdk; la línea base, diagnóstico §2.9, no tenía límite de longitud de línea.)

#### Scenario: línea que excede 16 MB
- **WHEN** la línea leída de stdin excede 16 MB de longitud
- **THEN** la respuesta es `{"id":null,"error":{"code":-32700,...}}` y la sesión continúa
