# Spec Delta

## ADDED Requirements

### Requirement: Guardado atómico
Las acciones de escritura de `word` (`replace_text`, `append_text` y `create` sobre `.docx`) SHALL guardar el documento de forma atómica mediante fichero temporal `<nombre>.mcp_tmp` y reemplazo: si el guardado falla, no SHALL quedar ningún fichero `.mcp_tmp` en el directorio y el documento original SHALL quedar intacto. (Requirement nuevo — propuesta fix-excel-word-tmp-cleanup: corrige el quirk Q-06 del diagnóstico §3, `WordTool.saveDocx` sin limpieza en fallo; convención: spec excel «Escritura de celdas y rangos».)

#### Scenario: guardado con éxito
- **WHEN** `replace_text` completa en un `.docx`
- **THEN** el documento se guarda y no queda fichero `.mcp_tmp`

#### Scenario: guardado fallido
- **WHEN** el reemplazo del documento falla durante una escritura
- **THEN** el resultado es `isError:true`, no queda `<nombre>.mcp_tmp` y el documento original conserva su contenido anterior
