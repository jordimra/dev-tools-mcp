# Spec Delta

## MODIFIED Requirements

### Requirement: Enumeración de herramientas
El servidor SHALL exponer en `tools/list` las 30 herramientas registradas (`echo`, `system_info`, `file`, `shell`, `markdown`, `sqlite`, `pdf`, `excel`, `word`, `git`, `maven`, `clipboard`, `diff`, `csv`, `xml`, `json`, `properties`, `process`, `registry`, `service`, `datetime`, `encoding`, `hash`, `template`, `zip`, `ocr`, `disasm_com`, `cfg_com`, `annotate_dos_calls`, `string_scan`), cada una con `name`, `description` e `inputSchema`. (Línea base: diagnóstico §2.1, P-02; ampliación: propuesta add-tool-suite; ampliación: propuesta add-ocr-tool; ampliación: propuesta add-com-analysis-tools.)

#### Scenario: tools/list tras el handshake
- **WHEN** el cliente envía `tools/list`
- **THEN** el resultado contiene un array `tools` con las 30 herramientas y su `inputSchema` (JSON Schema del objeto de argumentos)
