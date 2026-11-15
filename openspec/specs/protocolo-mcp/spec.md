# Protocolo MCP (stdio)

## Purpose
Define el transporte y la superficie de protocolo del servidor: JSON-RPC 2.0 línea a línea sobre stdin/stdout, las operaciones MCP soportadas (tools-only) y la semántica de errores, de modo que cualquier cliente MCP estándar pueda interactuar con el servidor de forma predecible.

## Requirements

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

### Requirement: Enumeración de herramientas
El servidor SHALL exponer en `tools/list` las 33 herramientas registradas
(`echo`, `system_info`, `file`, `shell`, `markdown`, `sqlite`, `pdf`, `excel`,
`word`, `git`, `maven`, `clipboard`, `diff`, `csv`, `xml`, `json`,
`properties`, `process`, `registry`, `service`, `datetime`, `encoding`,
`hash`, `template`, `zip`, `ocr`, `browser`, `http`, `yaml`, `disasm_com`,
`cfg_com`, `annotate_dos_calls`, `string_scan`), cada una con `name`,
`description` e `inputSchema`. (Línea base: diagnóstico §2.1, P-02;
ampliación: propuesta add-tool-suite; ampliación: propuesta add-ocr-tool;
ampliación: propuesta add-com-analysis-tools; ampliación: propuesta
add-browser-control — requirement corregido por fix-protocolo-mcp-tools-list: el cambio
add-browser-control añadió `browser` y actualizó el test de caracterización
(31) sin sincronizar esta spec; ampliación: propuesta add-http-tool — 32 herramientas;
ampliación: propuesta add-yaml-tool — 33 herramientas asumiendo activo el delta
add-http-tool, design D5.)

#### Scenario: tools/list tras el handshake
- **WHEN** el cliente envía `tools/list`
- **THEN** el resultado contiene un array `tools` con las 33 herramientas y su `inputSchema` (JSON Schema del objeto de argumentos)

### Requirement: Ping de salud
El servidor SHALL responder a `ping` con un resultado vacío `{}`.

#### Scenario: ping
- **WHEN** el cliente envía `{"id":1,"method":"ping"}`
- **THEN** el resultado es `{}`

### Requirement: Notificaciones sin respuesta
El servidor SHALL procesar las notificaciones (mensajes sin `id`) sin emitir respuesta en stdout, registrándolas solo en stderr.

#### Scenario: notifications/initialized
- **WHEN** el cliente envía `{"method":"notifications/initialized"}` sin `id`
- **THEN** no hay línea de respuesta en stdout y en stderr aparece el registro de la notificación

### Requirement: Ejecución de herramientas
El servidor SHALL ejecutar la herramienta indicada en `tools/call` y devolver su salida como un único contenido de texto con `isError:false`.

#### Scenario: llamada exitosa a echo
- **WHEN** el cliente invoca `echo` con `arguments.message`
- **THEN** el resultado es `content:[{type:"text",text:<mensaje>}]` con `isError:false`

### Requirement: Errores a nivel de herramienta
Los errores de ejecución de una herramienta (herramienta inexistente, argumentos inválidos, excepciones) SHALL devolverse como resultado JSON-RPC válido con `isError:true` y el mensaje en el contenido de texto, y no como error JSON-RPC.

#### Scenario: herramienta inexistente
- **WHEN** el cliente invoca `tools/call` con `name` no registrado
- **THEN** el resultado tiene `isError:true` y texto "Herramienta no encontrada: ..."

#### Scenario: argumento requerido ausente
- **WHEN** el cliente invoca `echo` sin `arguments.message`
- **THEN** el resultado tiene `isError:true` y texto indicando el argumento que falta

#### Scenario: excepción durante la ejecución
- **WHEN** la herramienta lanza una excepción (p. ej. error SQL)
- **THEN** el resultado tiene `isError:true` con el mensaje de la excepción y el servidor sigue sirviendo peticiones

### Requirement: Métodos no soportados
El servidor SHALL responder el error JSON-RPC `-32601` a cualquier método no implementado (p. ej. `prompts/*`, `resources/*`), con un mensaje que incluya el nombre del método. El texto del mensaje lo emite la librería SDK (`Method not found: <método>`). (Fuente: línea base, diagnóstico §2.1 P-06 — código y semántica conservados; el texto del mensaje pasa a ser el del SDK, declarado en la propuesta migrate-to-official-mcp-sdk.)

#### Scenario: método desconocido con id
- **WHEN** el cliente envía `{"id":7,"method":"metodo_desconocido"}`
- **THEN** la respuesta es un error JSON-RPC `code:-32601` cuyo mensaje contiene `metodo_desconocido`

### Requirement: Errores de sintaxis JSON
El servidor SHALL responder el error `-32700` con `id:null` cuando la línea leída no sea JSON válido, y SHALL seguir procesando el resto de la sesión.

#### Scenario: línea que no es JSON
- **WHEN** la línea leída de stdin no es JSON válido
- **THEN** la respuesta es `{"id":null,"error":{"code":-32700,...}}` y la sesión continúa

### Requirement: Parámetros de tipo incorrecto no deben interrumpir la sesión
Al recibir `tools/call` con `params` o `arguments` que no sean objetos, el servidor SHALL responder el error JSON-RPC `-32602` (Invalid params) y SHALL seguir sirviendo peticiones. Este requisito corrige el defecto D-01 de la línea base (hoy el proceso termina con ClassCastException); DEC-1.

#### Scenario: arguments como array
- **WHEN** el cliente envía `tools/call` con `arguments:["x"]`
- **THEN** la respuesta es un error `-32602` y la siguiente petición de la sesión recibe respuesta normalmente

#### Scenario: params como array
- **WHEN** el cliente envía `tools/call` con `params:[1]`
- **THEN** la respuesta es un error `-32602` y la sesión continúa

### Requirement: Fin de sesión por EOF
El servidor SHALL terminar de forma limpa (código de salida 0) cuando stdin alcanza EOF, y SHALL registrar la finalización en stderr.

#### Scenario: cierre del flujo de entrada
- **WHEN** el cliente cierra stdin
- **THEN** el proceso termina con código 0 y stderr contiene "[MCP] Servidor finalizado."

### Requirement: Gateo de operaciones tras el handshake
El servidor SHALL procesar `ping`, `tools/list` y `tools/call` únicamente
tras el handshake completo (`initialize` + `notifications/initialized`);
antes no devolverá respuesta de éxito para esas peticiones. `initialize` no
está sujeta al gateo. (Fuente: requirement nuevo declarado en la propuesta
migrate-to-official-mcp-sdk; sesión del SDK 2.1.0 verificada. Línea base,
diagnóstico §2.1: sin gateo. Recuento actualizado por
fix-protocolo-mcp-tools-list (31); ampliación: propuesta add-http-tool
(32 herramientas); ampliación: propuesta add-yaml-tool (33 herramientas).)

#### Scenario: tools/list antes del handshake
- **WHEN** el cliente envía `tools/list` sin haber enviado antes `initialize` ni `notifications/initialized`
- **THEN** el servidor no devuelve un resultado que contenga la lista de herramientas

#### Scenario: tools/list tras el handshake completo
- **WHEN** el cliente completa el handshake y envía `tools/list`
- **THEN** el resultado contiene el array `tools` con las 33 herramientas y su `inputSchema`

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
