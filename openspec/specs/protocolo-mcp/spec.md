# Protocolo MCP (stdio)

## Purpose
Define el transporte y la superficie de protocolo del servidor: JSON-RPC 2.0 línea a línea sobre stdin/stdout, las operaciones MCP soportadas (tools-only) y la semántica de errores, de modo que cualquier cliente MCP estándar pueda interactuar con el servidor de forma predecible.

## Requirements

### Requirement: Handshake de inicialización
El servidor SHALL responder a `initialize` con `protocolVersion` `2025-06-18`, `capabilities.tools` y `serverInfo` (`dev-tools-mcp` / `1.0.0`), sin depender de la versión propuesta por el cliente.

#### Scenario: initialize con parámetros vacíos
- **WHEN** el cliente envía `{"id":1,"method":"initialize","params":{}}`
- **THEN** la respuesta es un resultado JSON-RPC 2.0 con `protocolVersion:"2025-06-18"`, `capabilities:{tools:{}}` y `serverInfo:{name:"dev-tools-mcp",version:"1.0.0"}`

#### Scenario: cliente propone otra versión de protocolo
- **WHEN** el cliente envía `initialize` con `params.protocolVersion` distinto
- **THEN** el servidor responde igualmente con `2025-06-18` (comportamiento observado y congelado)

### Requirement: Enumeración de herramientas
El servidor SHALL exponer en `tools/list` las 30 herramientas registradas (`echo`, `system_info`, `file`, `shell`, `markdown`, `sqlite`, `pdf`, `excel`, `word`, `git`, `maven`, `clipboard`, `diff`, `csv`, `xml`, `json`, `properties`, `process`, `registry`, `service`, `datetime`, `encoding`, `hash`, `template`, `zip`, `ocr`, `disasm_com`, `cfg_com`, `annotate_dos_calls`, `string_scan`), cada una con `name`, `description` e `inputSchema`. (Línea base: diagnóstico §2.1, P-02; ampliación: propuesta add-tool-suite; ampliación: propuesta add-ocr-tool; ampliación: propuesta add-com-analysis-tools.)

#### Scenario: tools/list tras el handshake
- **WHEN** el cliente envía `tools/list`
- **THEN** el resultado contiene un array `tools` con las 30 herramientas y su `inputSchema` (JSON Schema del objeto de argumentos)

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
El servidor SHALL responder el error JSON-RPC `-32601` indicando el nombre del método a cualquier método no implementado (p. ej. `prompts/*`, `resources/*`).

#### Scenario: método desconocido con id
- **WHEN** el cliente envía `{"id":7,"method":"metodo_desconocido"}`
- **THEN** la respuesta es un error JSON-RPC `code:-32601` con el nombre del método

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
