# Herramienta Registro de Windows (registry)

## Purpose
Acceso de solo lectura a claves y valores del registro de Windows, expuesto como herramienta `registry`.

## Requirements

### Requirement: Listado de claves y valores
La acción `list` SHALL devolver las subclaves y los valores (nombre, tipo, datos) de la clave indicada por `path`, con un límite de 200 entradas y 200 caracteres por valor, con aviso de truncamiento. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de salidas acotadas: diagnóstico §1.)

#### Scenario: listado de una clave
- **WHEN** se invoca `list` sobre una clave existente
- **THEN** la respuesta contiene sus subclaves y valores con tipo y datos

#### Scenario: truncado de valor largo
- **WHEN** un valor supera los 200 caracteres
- **THEN** los datos se devuelven truncados con aviso

### Requirement: Lectura de valores individuales
La acción `get` SHALL devolver el tipo y los datos del valor indicado bajo una clave, y SHALL responder `isError:true` cuando la clave o el valor no existen. (Requirement nuevo — propuesta add-tool-suite; convención de línea base de errores con la ruta indicada: R-09, diagnóstico §4.)

#### Scenario: valor existente
- **WHEN** se invoca `get` sobre un `clave\valor` existente
- **THEN** la respuesta contiene el tipo y los datos completos del valor

#### Scenario: valor inexistente
- **WHEN** el valor no existe
- **THEN** el resultado es `isError:true` indicando la ruta consultada

### Requirement: Alcance de solo lectura
La herramienta `registry` SHALL NO exponer acciones de escritura, creación ni borrado de claves o valores del registro. (Requirement nuevo — propuesta add-tool-suite; decisión de alcance: solo lectura.)

#### Scenario: sin acciones de escritura
- **WHEN** el cliente consulta `tools/list`
- **THEN** el `inputSchema` de `registry` no incluye acciones set, write ni delete

### Requirement: Portabilidad
En sistemas operativos sin registro, las acciones SHALL responder `isError:true` con un mensaje indicando que el SO no está soportado. (Requirement nuevo — propuesta add-tool-suite; config: Windows-first.)

#### Scenario: SO no soportado
- **WHEN** se invoca `list` en un sistema sin registro
- **THEN** el resultado es `isError:true` indicando que el SO no está soportado
