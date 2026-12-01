# Spec Delta

## MODIFIED Requirements

### Requirement: Lectura de hojas
La acción `read_sheet` SHALL leer la hoja como tabla alineada, saltando las filas iniciales vacías, limitando a `max_rows` (por defecto 200) con aviso, y autodetectando la última columna usada. Una columna completamente vacía SHALL formatearse sin error de formateo y aparecer en la tabla como columna vacía. (Requirement modificado — propuesta fix-excel-empty-column-format: defecto no capturado por E-04/E-05, diagnóstico §3; línea base: spec excel «Lectura de hojas».)

#### Scenario: hoja con datos
- **WHEN** se lee una hoja con 3 filas
- **THEN** la respuesta muestra la tabla con los valores

#### Scenario: hoja vacía
- **WHEN** la hoja no tiene datos
- **THEN** la respuesta indica que la hoja está vacía

#### Scenario: hoja con columna inicial vacía
- **WHEN** se lee una hoja cuyos datos empiezan en la columna B (la columna A es completamente vacía)
- **THEN** la respuesta es la tabla alineada con los valores y sin resultado `isError` ni error de formateo

### Requirement: Lectura de rangos
La acción `read_range` SHALL leer el rango en notación A1 indicado; un rango sin datos SHALL informar "(sin datos en este rango)". Un rango que incluya columnas completamente vacías SHALL formatearse sin error de formateo. (Requirement modificado — propuesta fix-excel-empty-column-format: mismo defecto que «Lectura de hojas»; línea base: spec excel «Lectura de rangos», diagnóstico E-04/E-05 §3.)

#### Scenario: rango A1:B3
- **WHEN** se lee `A1:B3`
- **THEN** la tabla contiene exactamente esas filas y columnas

#### Scenario: rango con columna vacía
- **WHEN** se lee `A1:C3` y la columna B está completamente vacía
- **THEN** la respuesta es la tabla alineada con los valores de las columnas A y C, sin resultado `isError` ni error de formateo
