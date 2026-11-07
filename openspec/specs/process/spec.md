# Herramienta Procesos (process)

## Purpose
Listado de procesos de Windows, terminación por PID o nombre y consulta de puertos en escucha, expuestos como herramienta `process`.

## Requirements

### Requirement: Listado de procesos
La acción `list` SHALL devolver una tabla de procesos (PID, nombre, memoria) con un filtro opcional por nombre, insensible a mayúsculas, y un límite de 500 entradas con aviso de truncamiento. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: listado completo
- **WHEN** se invoca `list` sin filtros
- **THEN** la respuesta es una tabla de procesos con PID, nombre y memoria

#### Scenario: filtro por nombre
- **WHEN** se invoca `list` con `name:java`
- **THEN** solo se devuelven los procesos cuyo nombre coincide

### Requirement: Terminación de procesos
La acción `kill` SHALL terminar un proceso por `pid` o por `name` (todos los procesos con ese nombre exacto), y SHALL responder `isError:true` cuando el proceso no existe o la terminación no es posible por privilegios, sin terminar ningún otro proceso. (Requirement nuevo — propuesta add-tool-suite; alcance DEC-4 extendido a herramientas de sistema por la propuesta, riesgo declarado.)

#### Scenario: kill por PID
- **WHEN** se invoca `kill` con el PID de un proceso en ejecución
- **THEN** el proceso es terminado y la respuesta lo confirma

#### Scenario: proceso inexistente
- **WHEN** se invoca `kill` con un PID desconocido
- **THEN** el resultado es `isError:true` indicando que el proceso no se encontró

#### Scenario: acceso denegado
- **WHEN** el proceso no puede terminarse por falta de privilegios
- **THEN** el resultado es `isError:true` con un mensaje claro (alcance local aceptado, DEC-4)

### Requirement: Puertos en escucha
La acción `ports` SHALL listar los puertos TCP en escucha con el PID propietario, con filtro opcional por número de puerto y un límite de 500 entradas con aviso de truncamiento. (Requirement nuevo — propuesta add-tool-suite.)

#### Scenario: puertos en escucha
- **WHEN** se invoca `ports` sin filtros
- **THEN** la respuesta es una tabla de puerto, protocolo, estado y PID

#### Scenario: filtro por puerto
- **WHEN** se invoca `ports` con `port:8080`
- **THEN** solo se devuelve la entrada del puerto 8080, o se indica que el puerto está libre
