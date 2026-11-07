# Spec Delta

## MODIFIED Requirements

### Requirement: Alcance de desarrollo local
Las herramientas de alto privilegio (`shell`, `file`, `sqlite`, `process`, `service`, `registry`) SHALL operar sin sandbox, allow-lists ni aislamiento de rutas, con los permisos del usuario del servidor; este alcance (riesgos R-01…R-04, extendido a las herramientas de sistema por la propuesta add-tool-suite) es explícitamente aceptado para uso local de desarrollo (DEC-4, ampliado por add-tool-suite) y cualquier cambio de alcance requerirá una propuesta explícita.

#### Scenario: acceso a rutas arbitrarias
- **WHEN** el cliente indica una ruta fuera del directorio del servidor
- **THEN** la operación se permite (alcance aceptado)

#### Scenario: operación de sistema sin privilegios
- **WHEN** `service stop` o `process kill` no puede completarse por falta de privilegios
- **THEN** el resultado es `isError:true` con un mensaje claro (el alcance sin sandbox se mantiene, DEC-4)

## ADDED Requirements

### Requirement: Límites de líneas y entradas de las herramientas de add-tool-suite
El servidor SHALL acotar las salidas de las herramientas nuevas por número de líneas o entradas: `git` 2000 líneas, `diff` 2000 líneas, `csv` 500 filas, `properties` 500 claves, `process` 500 entradas, `registry` 200 entradas y 200 caracteres por valor, `service` 200 entradas, `zip` 500 entradas y `maven` 300 s de timeout. (Propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: truncado con aviso
- **WHEN** una salida de una herramienta nueva supera su límite de líneas o entradas
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado

### Requirement: Límites de caracteres de las herramientas de add-tool-suite
El servidor SHALL acotar las salidas de las herramientas nuevas por número de caracteres: `maven` 50 000, `clipboard` 100 000, `xml` 100 000, `json` 100 000, `encoding` 50 000 y `template` 100 000. (Propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: truncado con aviso
- **WHEN** la salida de `json`, `xml` o `template` supera los 100 000 caracteres
- **THEN** se devuelve el contenido acotado con un aviso explícito del límite alcanzado
