# Herramienta Excel

## Purpose
Define la lectura y manipulación de libros Excel (.xlsx/.xls) a través de la herramienta `excel` (Apache POI): creación, listado de hojas, lectura de celdas y rangos, inspección de celdas, escritura de valores, búsqueda y metadatos, incluyendo la detección automática de tipos y los comportamientos congelados de la línea base.

## Requirements

### Requirement: Creación de libros
La acción `create` SHALL crear libros `.xlsx` u `.xls` con una hoja (por defecto `Hoja1`) y una matriz de valores opcional; si el fichero existe y no se indica `overwrite:true` SHALL responder error; el título solo se aplica en `.xlsx` (con aviso en `.xls`).

#### Scenario: creación con matriz
- **WHEN** se crea un `.xlsx` con una matriz de 3×2 valores
- **THEN** la respuesta indica el número de celdas escritas y la hoja

#### Scenario: sobre existente sin overwrite
- **WHEN** el fichero ya existe y no se pasa `overwrite`
- **THEN** el resultado es un error indicando que el fichero ya existe

### Requirement: Listado de hojas
La acción `list_sheets` SHALL enumerar las hojas con índice 0-based, marcar la hoja activa e indicar las filas aproximadas.

#### Scenario: libro con una hoja activa
- **WHEN** se lista un libro de una hoja
- **THEN** la línea muestra el índice, el nombre, "← activa" y las filas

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

### Requirement: Inspección de celdas
La acción `cell_info` SHALL reportar tipo, valor, fórmula (y su resultado calculado si existe), formato, alineación, negrita y comentario; una celda vacía SHALL reportarse como tal.

#### Scenario: celda numérica
- **WHEN** se inspecciona una celda numérica
- **THEN** la respuesta indica "Tipo: numérico" y su valor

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

### Requirement: Metadatos del libro
La acción `info` SHALL reportar formato (.xlsx OOXML o .xls BIFF8), hojas, hoja activa y las propiedades core cuando estén disponibles.

#### Scenario: info de .xls
- **WHEN** se informa de un libro `.xls`
- **THEN** la respuesta indica "Formato: .xls (BIFF8)"

### Requirement: Búsqueda en libro
La acción `find` SHALL buscar texto en todas las hojas de forma insensible a mayúsculas (sensible a acentos, congelado Q-01), devolviendo hoja/celda/valor, limitada a 100 coincidencias.

#### Scenario: coincidencia case-insensitive
- **WHEN** se busca `beta` y existe la celda `Beta`
- **THEN** la celda aparece en los resultados

#### Scenario: acento no normalizado
- **WHEN** se busca `alfa` y la celda contiene `Álfa`
- **THEN** no hay coincidencias

### Requirement: Detección de formato
La apertura de libros SHALL soportar `.xlsx`/`.xlsm` (OOXML) y `.xls` (BIFF); la creación con extensión no soportada SHALL responder error.

#### Scenario: extensión no soportada en create
- **WHEN** `create` apunta a un fichero `.csv`
- **THEN** el resultado es un error indicando que solo se soporta .xlsx o .xls
