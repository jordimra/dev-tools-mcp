# Spec Delta

## MODIFIED Requirements

### Requirement: Enumeración de herramientas
El servidor SHALL exponer en `tools/list` las 26 herramientas registradas (`echo`, `system_info`, `file`, `shell`, `markdown`, `sqlite`, `pdf`, `excel`, `word`, `git`, `maven`, `clipboard`, `diff`, `csv`, `xml`, `json`, `properties`, `process`, `registry`, `service`, `datetime`, `encoding`, `hash`, `template`, `zip`, `ocr`), cada una con `name`, `description` e `inputSchema`. (Línea base: diagnóstico §2.1, P-02; ampliación: propuesta add-tool-suite; ampliación: propuesta add-ocr-tool.)

#### Scenario: tools/list tras el handshake
- **WHEN** el cliente envía `tools/list`
- **THEN** el resultado contiene un array `tools` con las 26 herramientas y su `inputSchema` (JSON Schema del objeto de argumentos)
