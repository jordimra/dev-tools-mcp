# Spec Delta

## MODIFIED Requirements

### Requirement: Escritura de celdas y rangos
Las acciones `write_cell` y `write_range` SHALL escribir valores detectando automáticamente fórmulas (`=...`), booleanos, números y texto, y SHALL guardar el libro de forma atómica mediante fichero temporal y reemplazo: si el guardado falla (error al escribir el temporal o al reemplazar), no SHALL quedar ningún fichero `<nombre>.mcp_tmp` en el directorio y el libro original SHALL quedar intacto. (Requirement modificado — propuesta fix-excel-word-tmp-cleanup: corrige el quirk Q-06 del diagnóstico §3; línea base: spec excel «Escritura de celdas y rangos».)

#### Scenario: escritura numérica
- **WHEN** se escribe `99` en una celda
- **THEN** el valor se guarda como numérico y una relectura lo confirma

#### Scenario: escritura de fórmula
- **WHEN** el valor empieza por `=`
- **THEN** la celda se guarda como fórmula

#### Scenario: guardado fallido
- **WHEN** el reemplazo del libro falla durante una escritura
- **THEN** el resultado es `isError:true`, no queda `<nombre>.mcp_tmp` en el directorio y el libro original conserva su contenido anterior
