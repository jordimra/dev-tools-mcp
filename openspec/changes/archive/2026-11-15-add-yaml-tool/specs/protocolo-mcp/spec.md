# Spec Delta

## MODIFIED Requirements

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