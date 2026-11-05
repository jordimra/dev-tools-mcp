# Herramienta SQLite

## Purpose
Define el acceso a bases de datos SQLite a través de la herramienta `sqlite` (consultas, sentencias DML/DDL, introspección de tablas e índices y listado de bases de datos), sus límites, la semántica de errores y el alcance de escritura sin restricciones (riesgo documentado, R-03).

## Requirements

### Requirement: Consultas SELECT
La acción `query` SHALL devolver las filas en una tabla de texto alineada con el conteo de filas, limitadas por `max_rows` (por defecto 100) con aviso cuando se alcance el límite.

#### Scenario: consulta con ordenación
- **WHEN** se ejecuta un SELECT con ORDER BY
- **THEN** la respuesta muestra la tabla y el conteo "N fila(s)"

#### Scenario: límite de filas
- **WHEN** la consulta devuelve más filas que `max_rows`
- **THEN** se devuelven `max_rows` filas con el aviso "(límite alcanzado; usa max_rows para ampliar)"

### Requirement: Sentencias DML y DDL
La acción `execute` SHALL ejecutar sentencias INSERT/UPDATE/DELETE/CREATE/DROP y SHALL reportar el número de filas afectadas.

#### Scenario: inserción múltiple
- **WHEN** se ejecuta un INSERT con varios valores
- **THEN** la respuesta indica el número de filas afectadas

### Requirement: Listado de tablas
La acción `list_tables` SHALL enumerar las tablas y vistas de la base de datos indicando su tipo, o un mensaje si no existen.

#### Scenario: base con una tabla
- **WHEN** la base contiene una tabla `productos`
- **THEN** los resultados muestran `productos` con tipo `table`

### Requirement: Descripción de tabla
La acción `describe_table` SHALL devolver las columnas (tipo, not null, valor por defecto, posición de PK) y los índices de la tabla; si la tabla no existe SHALL responder error.

#### Scenario: tabla con PK
- **WHEN** se describe una tabla con columna PK
- **THEN** esa columna aparece con `PK1` y su valor de `not_null`

#### Scenario: tabla inexistente
- **WHEN** el nombre de tabla no existe
- **THEN** el resultado es un error "Tabla no encontrada: ..."

### Requirement: Listado de bases de datos
La acción `list_databases` SHALL enumerar los ficheros `.db`, `.sqlite` y `.sqlite3` del directorio indicado (por defecto el CWD) con tamaño y ruta.

#### Scenario: directorio con base
- **WHEN** el directorio contiene `diag.db`
- **THEN** la respuesta lista el fichero con su tamaño y ruta absoluta

### Requirement: Errores SQL
Los errores de SQL SHALL devolverse como error de herramienta (`isError:true`) con el mensaje del driver.

#### Scenario: consulta a tabla inexistente
- **WHEN** el SELECT referencia una tabla que no existe
- **THEN** el resultado tiene `isError:true` y el mensaje "Error SQL: [SQLITE_ERROR] ..."

### Requirement: Formato de valores numéricos
Los valores REAL SHALL representarse mediante su notación decimal estándar (p. ej. `20.0`), sin supresión de decimales (comportamiento congelado, Q-04).

#### Scenario: valor entero en columna REAL
- **WHEN** una columna REAL contiene el valor 20
- **THEN** la celda se muestra como `20.0`

### Requirement: Alcance de escritura (riesgo aceptado)
La acción `execute` SHALL permitir cualquier DDL/DML sin restricciones de solo lectura; este alcance de desarrollo local es un riesgo documentado y aceptado (R-03, DEC-4).

#### Scenario: DROP permitido
- **WHEN** se ejecuta `DROP TABLE`
- **THEN** la sentencia se ejecuta y la tabla desaparece
