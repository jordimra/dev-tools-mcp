# Spec Delta

## Purpose

Lectura, filtrado, transformación y escritura de ficheros CSV, expuestos como herramienta `csv`, con salidas acotadas y codificación UTF-8.

## ADDED Requirements

### Requirement: Lectura de CSV
La acción `read` SHALL parsear un CSV (RFC 4180: campos entre comillas, saltos de línea dentro de comillas, delimitador configurable) y SHALL devolver la tabla con cabecera y el número de filas, acotada a 500 filas por defecto con aviso de truncamiento. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: spec excel, «read_sheet».)

#### Scenario: lectura con cabecera
- **WHEN** se invoca `read` sobre un CSV con fila de cabeceras
- **THEN** la respuesta es una tabla alineada y el recuento de filas excluye la cabecera

#### Scenario: campos entre comillas
- **WHEN** un campo contiene comas y está entre comillas
- **THEN** se parsea como un único campo

#### Scenario: límite de filas
- **WHEN** el CSV tiene más de 500 filas y no se indica `max_rows`
- **THEN** se devuelven 500 filas y se incluye un aviso de límite alcanzado

### Requirement: Filtrado
La acción `filter` SHALL aplicar una condición de igualdad o regex sobre una columna nombrada, insensible a mayúsculas por defecto, y SHALL devolver la tabla filtrada con el número de filas coincidentes. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de búsquedas case-insensitive: diagnóstico §2.6, Q-01.)

#### Scenario: filtro de igualdad
- **WHEN** se invoca `filter` con `column:ciudad, value:Madrid`
- **THEN** la respuesta contiene únicamente las filas coincidentes

#### Scenario: sin coincidencias
- **WHEN** ninguna fila cumple la condición
- **THEN** la respuesta indica 0 filas (no es un error)

### Requirement: Escritura de CSV
La acción `write` SHALL crear un CSV a partir de una lista de filas (con cabecera opcional), creando los directorios intermedios, y SHALL requerir la flag `overwrite` explícita cuando el fichero ya exista. (Requirement nuevo — propuesta add-tool-suite; convenciones de línea base: spec excel «create» y spec file «Escritura y append».)

#### Scenario: escritura con acentos
- **WHEN** se invoca `write` con filas que contienen acentos
- **THEN** el fichero se escribe en UTF-8 y una `read` posterior devuelve los valores idénticos

#### Scenario: fichero existente sin overwrite
- **WHEN** el destino existe y no se indica `overwrite`
- **THEN** el resultado es `isError:true` sugiriendo `overwrite:true`
